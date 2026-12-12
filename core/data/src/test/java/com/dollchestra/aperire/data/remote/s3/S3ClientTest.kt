package com.dollchestra.aperire.data.remote.s3

import com.dollchestra.aperire.domain.book.BookImportOrigin
import com.dollchestra.aperire.domain.book.BookSourceOrigin
import com.dollchestra.aperire.domain.library.CloudImportSource
import com.dollchestra.aperire.domain.system.CloudServiceType
import com.dollchestra.aperire.domain.system.S3Config
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files
import java.time.Instant

class S3ClientTest {

    @Test
    fun sigV4_matchesOfficialAwsGetObjectVector() {
        // AWS S3 Signature Version 4 official GET Object test vector
        val config = S3Config(
            endpointUrl = "https://s3.amazonaws.com",
            region = "us-east-1",
            bucket = "examplebucket",
            accessKeyId = "AKIAIOSFODNN7EXAMPLE",
            secretAccessKey = "wJalrXUtnFEMI/K7MDENG/bPxRfiCYEXAMPLEKEY",
            pathStyle = false
        )
        val target = requireNotNull(S3Signer.buildTarget(config, objectKey = "test.txt"))
        val request = S3Signer.buildSignedRequest(
            config = config,
            method = "GET",
            target = target,
            payloadHash = S3Signer.EMPTY_PAYLOAD_HASH,
            extraHeaders = mapOf("Range" to "bytes=0-9"),
            instant = Instant.parse("2013-05-24T00:00:00Z")
        )

        assertEquals("https://examplebucket.s3.amazonaws.com/test.txt", request.url.toString())
        assertEquals("20130524T000000Z", request.header("x-amz-date"))
        assertEquals(S3Signer.EMPTY_PAYLOAD_HASH, request.header("x-amz-content-sha256"))
        assertEquals(
            "AWS4-HMAC-SHA256 Credential=AKIAIOSFODNN7EXAMPLE/20130524/us-east-1/s3/aws4_request, " +
                "SignedHeaders=host;range;x-amz-content-sha256;x-amz-date, " +
                "Signature=f0e8bdb87c964420e857bd35b5d6ed310bd44f0170aba48dd91039c6036bdb41",
            request.header("Authorization")
        )
    }

    @Test
    fun buildTarget_encodesUnicodeAndSpecialCharsAcrossAddressingStyles() {
        val pathStyleConfig = S3Config(
            endpointUrl = "http://192.168.1.10:9000",
            region = "us-east-1",
            bucket = "my-books",
            accessKeyId = "ak",
            secretAccessKey = "sk",
            pathStyle = true
        )
        val pathTarget = requireNotNull(
            S3Signer.buildTarget(
                config = pathStyleConfig,
                objectKey = "轻小说/Book (1)+测试.epub",
                queryParams = listOf("prefix" to "轻小说/", "list-type" to "2")
            )
        )
        assertEquals("192.168.1.10:9000", pathTarget.hostHeader)
        assertEquals(
            "/my-books/%E8%BD%BB%E5%B0%8F%E8%AF%B4/Book%20%281%29%2B%E6%B5%8B%E8%AF%95.epub",
            pathTarget.canonicalUri
        )
        assertEquals(
            "list-type=2&prefix=%E8%BD%BB%E5%B0%8F%E8%AF%B4%2F",
            pathTarget.canonicalQuery
        )
        assertEquals(pathTarget.canonicalUri, pathTarget.url.encodedPath)

        val vhostConfig = pathStyleConfig.copy(
            endpointUrl = "https://oss-cn-hangzhou.aliyuncs.com",
            pathStyle = false
        )
        val vhostTarget = requireNotNull(S3Signer.buildTarget(vhostConfig, objectKey = "Aperire/sync_snapshot.json"))
        assertEquals("my-books.oss-cn-hangzhou.aliyuncs.com", vhostTarget.hostHeader)
        assertEquals("/Aperire/sync_snapshot.json", vhostTarget.canonicalUri)
    }

    @Test
    fun parseListObjectsV2Xml_parsesPrefixesObjectsAndPagination() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <ListBucketResult xmlns="http://s3.amazonaws.com/doc/2006-03-01/">
              <Name>my-books</Name>
              <Prefix>Library/</Prefix>
              <IsTruncated>true</IsTruncated>
              <NextContinuationToken>token-page-2</NextContinuationToken>
              <Contents>
                <Key>Library/</Key>
                <LastModified>2026-01-01T00:00:00.000Z</LastModified>
                <Size>0</Size>
              </Contents>
              <Contents>
                <Key>Library/Dune.epub</Key>
                <LastModified>2026-03-15T12:30:00.000Z</LastModified>
                <Size>2048576</Size>
              </Contents>
              <CommonPrefixes>
                <Prefix>Library/SciFi/</Prefix>
              </CommonPrefixes>
            </ListBucketResult>
        """.trimIndent()

        val page = parseListObjectsV2Xml(xml)
        assertTrue(page.isTruncated)
        assertEquals("token-page-2", page.nextContinuationToken)
        assertEquals(listOf("Library/SciFi/"), page.commonPrefixes)
        assertEquals(2, page.objects.size)
        assertEquals("Library/Dune.epub", page.objects[1].key)
        assertEquals(2048576L, page.objects[1].size)
        assertEquals(Instant.parse("2026-03-15T12:30:00.000Z").toEpochMilli(), page.objects[1].lastModifiedMillis)
    }

    @Test
    fun testConnection_fallsBackToSyncPrefixOnRootForbidden() = runBlocking {
        val seenQueries = mutableListOf<String?>()
        val client = createMockS3Client { request ->
            seenQueries.add(request.url.encodedQuery)
            if (request.url.queryParameter("prefix") == null) {
                textResponse(request, 403, "<Error><Code>AccessDenied</Code></Error>")
            } else {
                textResponse(request, 200, "<ListBucketResult><IsTruncated>false</IsTruncated></ListBucketResult>")
            }
        }
        val config = S3Config(
            endpointUrl = "https://r2.example.com",
            region = "auto",
            bucket = "books",
            accessKeyId = "ak",
            secretAccessKey = "sk",
            rootDirectory = "/Aperire"
        )

        val result = client.testConnection(config)
        assertTrue(result.isSuccess)
        assertEquals(2, seenQueries.size)
        assertTrue(seenQueries[1].orEmpty().contains("prefix=Aperire%2F"))
    }

    @Test
    fun listAllFilesRecursive_streamsPagesAndRespectsMaxDepth() = runBlocking {
        val client = createMockS3Client { request ->
            val token = request.url.queryParameter("continuation-token")
            val body = if (token == null) {
                """
                <ListBucketResult>
                  <IsTruncated>true</IsTruncated>
                  <NextContinuationToken>p2</NextContinuationToken>
                  <Contents><Key>Books/a.epub</Key><Size>100</Size></Contents>
                  <Contents><Key>Books/Sub/b.epub</Key><Size>200</Size></Contents>
                  <Contents><Key>Books/Sub/</Key><Size>0</Size></Contents>
                </ListBucketResult>
                """.trimIndent()
            } else {
                """
                <ListBucketResult>
                  <IsTruncated>false</IsTruncated>
                  <Contents><Key>Books/L1/L2/too-deep.epub</Key><Size>300</Size></Contents>
                  <Contents><Key>Books/L1/ok.txt</Key><Size>400</Size></Contents>
                </ListBucketResult>
                """.trimIndent()
            }
            textResponse(request, 200, body)
        }
        val config = S3Config(
            endpointUrl = "https://s3.example.com",
            bucket = "books",
            accessKeyId = "ak",
            secretAccessKey = "sk"
        )
        val pageSizes = mutableListOf<Int>()
        val result = client.listAllFilesRecursive(
            config = config,
            prefixPath = "/Books",
            maxDepth = 1,
            onPage = { pageSizes.add(it.size) }
        )

        assertTrue(result.isSuccess)
        val entries = result.getOrThrow()
        assertEquals(listOf(2, 1), pageSizes)
        assertEquals(listOf("/Books/a.epub", "/Books/Sub/b.epub", "/Books/L1/ok.txt"), entries.map { it.idOrPath })
    }

    @Test
    fun downloadAbsoluteFileWithProgress_resumesFromExistingPart() = runBlocking {
        var seenRangeHeader: String? = null
        val client = createMockS3Client { request ->
            seenRangeHeader = request.header("Range")
            binaryResponse(request, 206, "WORLD".toByteArray())
        }
        val config = S3Config(
            endpointUrl = "https://s3.example.com",
            bucket = "books",
            accessKeyId = "ak",
            secretAccessKey = "sk"
        )
        val tempFile = Files.createTempFile("s3_resume_", ".part").toFile()
        try {
            tempFile.writeText("HELLO")
            val result = client.downloadAbsoluteFileWithProgress(
                config = config,
                objectKey = "/Books/test.txt",
                targetFile = tempFile,
                resumeFromExisting = true
            )
            assertTrue(result.isSuccess)
            assertEquals("bytes=5-", seenRangeHeader)
            assertEquals("HELLOWORLD", tempFile.readText())
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun uploadAbsoluteFileWithProgress_usesUnsignedPayloadOnHttpsAndSha256OnHttp() = runBlocking {
        val payload = "sample-epub-payload".toByteArray()
        val expectedSha = S3Signer.sha256Hex(payload)
        var capturedHashHeader: String? = null
        var capturedBody: String? = null

        val client = createMockS3Client { request ->
            capturedHashHeader = request.header("x-amz-content-sha256")
            val sink = Buffer()
            request.body?.writeTo(sink)
            capturedBody = sink.readUtf8()
            textResponse(request, 200, "")
        }

        val httpsConfig = S3Config(
            endpointUrl = "https://r2.example.com",
            bucket = "books",
            accessKeyId = "ak",
            secretAccessKey = "sk"
        )
        val httpsResult = client.uploadAbsoluteFileWithProgress(
            config = httpsConfig,
            objectKey = "/Books/a.epub",
            contentLength = payload.size.toLong(),
            inputStreamProvider = { ByteArrayInputStream(payload) }
        )
        assertTrue(httpsResult.isSuccess)
        assertEquals(S3Signer.UNSIGNED_PAYLOAD, capturedHashHeader)
        assertEquals("sample-epub-payload", capturedBody)

        val httpConfig = httpsConfig.copy(endpointUrl = "http://192.168.1.10:9000")
        val httpResult = client.uploadAbsoluteFileWithProgress(
            config = httpConfig,
            objectKey = "/Books/a.epub",
            contentLength = payload.size.toLong(),
            inputStreamProvider = { ByteArrayInputStream(payload) }
        )
        assertTrue(httpResult.isSuccess)
        assertEquals(expectedSha, capturedHashHeader)
    }

    @Test
    fun downloadText_returnsNullOn404AndDomainModelsRecognizeS3Scheme() = runBlocking {
        val client = createMockS3Client { request ->
            textResponse(request, 404, "<Error><Code>NoSuchKey</Code></Error>")
        }
        val config = S3Config(
            endpointUrl = "https://s3.example.com",
            bucket = "books",
            accessKeyId = "ak",
            secretAccessKey = "sk"
        )

        val result = client.downloadText(config, "sync_snapshot.json")
        assertTrue(result.isSuccess)
        assertNull(result.getOrNull())

        val source = CloudImportSource(
            serviceType = CloudServiceType.S3,
            remoteIdOrPath = "/Books/Dune.epub",
            displayPath = "/Books/Dune.epub"
        )
        assertEquals("s3://Books/Dune.epub", source.canonicalUri)
        assertEquals(BookSourceOrigin.S3, BookSourceOrigin.inferFromUri(source.canonicalUri, isSandbox = false))
        assertEquals(BookImportOrigin.S3, BookSourceOrigin.S3.toImportOrigin())
        assertTrue(BookImportOrigin.S3.isCloud)
        assertFalse(S3Config().isValid)
    }

    private fun createMockS3Client(handler: (Request) -> Response): S3Client {
        val okHttp = OkHttpClient.Builder()
            .addInterceptor { chain -> handler(chain.request()) }
            .build()
        return S3Client(okHttp)
    }

    private fun textResponse(request: Request, code: Int, body: String): Response =
        Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(if (code in 200..299) "OK" else "Error")
            .body(body.toResponseBody("application/xml; charset=utf-8".toMediaType()))
            .build()

    private fun binaryResponse(request: Request, code: Int, bytes: ByteArray): Response =
        Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message("OK")
            .body(bytes.toResponseBody("application/octet-stream".toMediaType()))
            .build()
}
