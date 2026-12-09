import { afterEach, describe, expect, it } from "bun:test";
import {
  EXTENSION_API_VERSION,
  defineExtension,
  host,
  type ExtensionManifest,
  type ExtensionPlugin,
  type RemoteChapterContent,
  type RemoteWorkDetail,
  type RemoteWorkSummary,
} from "./index";

const TEST_MANIFEST: ExtensionManifest = {
  id: "example.source",
  name: "Example Source",
  version: "1.0.0",
  apiVersion: EXTENSION_API_VERSION,
  lang: "en",
  domains: ["example.com"],
  description: "Test extension manifest",
};

function createSummary(workId: string): RemoteWorkSummary {
  return {
    workId,
    title: `Work ${workId}`,
    authorName: "Author",
    status: "ongoing",
    metrics: [],
    badges: [],
    tags: [],
    webUrl: `https://example.com/works/${workId}`,
  };
}

function createPlugin(overrides: Partial<ExtensionPlugin> = {}): ExtensionPlugin {
  return {
    manifest: TEST_MANIFEST,
    matchUrl(url: string) {
      return url.includes("/works/") ? { type: "work", workId: "w1" } : null;
    },
    getCapabilities() {
      return {
        feeds: [],
        searchFilters: [],
        supportsSearch: true,
        supportsAuthorPage: true,
        supportsChapterPreview: false,
      };
    },
    async getFeed(request) {
      return { items: [createSummary("feed-1")], page: request.page, hasNextPage: false };
    },
    async search(request) {
      return { items: [createSummary(request.query)], page: request.page, hasNextPage: false };
    },
    async getAuthor(authorId, page) {
      return {
        authorId,
        name: "Author",
        webUrl: `https://example.com/authors/${authorId}`,
        works: [],
        hasNextPage: page === 1,
      };
    },
    async getWorkDetail(workId): Promise<RemoteWorkDetail> {
      return {
        workId,
        title: "Work Title",
        authorName: "Author",
        description: "Synopsis",
        language: "en",
        writingMode: "horizontal-tb",
        status: "completed",
        metrics: [],
        badges: [],
        tags: [],
        extraSections: [],
        webUrl: `https://example.com/works/${workId}`,
      };
    },
    async getToc(_workId, page) {
      return {
        items: [{ id: "ch1", title: "Chapter 1", isGroup: false }],
        page,
        hasNextPage: false,
      };
    },
    async getChapterContent(_workId, chapterId): Promise<RemoteChapterContent> {
      return {
        chapterId,
        title: "Chapter 1",
        bodyHtml: "<p>Hello</p>",
        imageUrls: [],
      };
    },
    ...overrides,
  };
}

afterEach(() => {
  delete globalThis.__aperireBridge;
  delete globalThis.__aperireExtension;
  delete globalThis.__aperireDispatch;
});

describe("Extension SDK contract", () => {
  it("exposes API version 1 and registers global extension dispatch", async () => {
    expect(EXTENSION_API_VERSION).toBe(1);

    const plugin = defineExtension(createPlugin());
    expect(globalThis.__aperireExtension).toBe(plugin);
    expect(globalThis.__aperireDispatch).toBeDefined();

    const dispatch = globalThis.__aperireDispatch!;
    expect(JSON.parse(await dispatch("manifest", ""))).toEqual(TEST_MANIFEST);
    expect(JSON.parse(await dispatch("matchUrl", JSON.stringify({ url: "https://example.com/works/w1" })))).toEqual({
      type: "work",
      workId: "w1",
    });
    expect(JSON.parse(await dispatch("getFeed", JSON.stringify({ feedId: "latest", page: 2 })))).toMatchObject({
      page: 2,
      hasNextPage: false,
    });
    expect(JSON.parse(await dispatch("getToc", JSON.stringify({ workId: "w1", page: 1 })))).toEqual({
      items: [{ id: "ch1", title: "Chapter 1", isGroup: false }],
      page: 1,
      hasNextPage: false,
    });
    expect(
      JSON.parse(await dispatch("getChapterContent", JSON.stringify({ workId: "w1", chapterId: "ch1" }))),
    ).toMatchObject({
      chapterId: "ch1",
      bodyHtml: "<p>Hello</p>",
    });
  });

  it("provides default fallbacks for optional extension methods and rejects unknown methods", async () => {
    defineExtension(createPlugin());
    const dispatch = globalThis.__aperireDispatch!;

    expect(JSON.parse(await dispatch("getFilterOptions", "{}"))).toEqual([]);
    expect(JSON.parse(await dispatch("checkAuthStatus", "{}"))).toEqual({ isLoggedIn: false });
    expect(JSON.parse(await dispatch("getUserCollection", JSON.stringify({ collectionId: "fav", page: 3 })))).toEqual({
      items: [],
      page: 3,
      hasNextPage: false,
    });
    await expect(dispatch("nonExistent", "{}")).rejects.toThrow("Unknown extension method: nonExistent");
  });

  it("delegates host bridge calls and guards missing native bridge", async () => {
    expect(host.storageGet("k")).toBeNull();
    host.storageSet("k", "v");
    host.log("info", "noop without bridge");
    await expect(host.fetch({ url: "https://example.com" })).rejects.toThrow("Host bridge __aperireBridge is not registered");

    const logs: Array<[string, string]> = [];
    const storage = new Map<string, string | null>();
    globalThis.__aperireBridge = {
      async fetch(requestJson: string) {
        const req = JSON.parse(requestJson) as { url: string };
        return JSON.stringify({ status: 200, finalUrl: req.url, body: "ok", headers: {} });
      },
      htmlSelectAll(_html: string, selector: string) {
        return JSON.stringify([{ tag: "p", text: selector, html: selector, outerHtml: `<p>${selector}</p>`, attrs: {} }]);
      },
      htmlSelectFirst(_html: string, selector: string) {
        return selector === ".missing" ? "null" : JSON.stringify({ tag: "div", text: "hit", html: "hit", outerHtml: "<div>hit</div>", attrs: {} });
      },
      htmlCleanChapter(html: string) {
        return html.trim();
      },
      storageGet(key: string) {
        return storage.get(key) ?? null;
      },
      storageSet(key: string, value: string | null) {
        storage.set(key, value);
      },
      log(level: string, message: string) {
        logs.push([level, message]);
      },
    };

    const res = await host.fetch({ url: "https://example.com/api" });
    expect(res.status).toBe(200);
    expect(res.body).toBe("ok");
    expect(host.htmlSelectAll("<p/>", "p")).toHaveLength(1);
    expect(host.htmlSelectFirst("<div/>", ".missing")).toBeNull();
    expect(host.htmlSelectFirst("<div/>", "div")?.text).toBe("hit");
    expect(host.htmlCleanChapter("  <p>a</p>  ")).toBe("<p>a</p>");

    host.storageSet("token", "abc");
    expect(host.storageGet("token")).toBe("abc");
    host.log("debug", "ready");
    expect(logs).toEqual([["debug", "ready"]]);
  });

  it("supports settings bridge, cascading filter context, cursors, and paginated TOC", async () => {
    const observedSettingsChanges: string[][] = [];
    const observedFilterCalls: Array<{ scope: string; fieldKey: string; query?: string; genre?: string }> = [];
    const observedCursors: Array<string | undefined> = [];

    defineExtension(
      createPlugin({
        async getFilterOptions(scope, fieldKey, context) {
          observedFilterCalls.push({
            scope,
            fieldKey,
            query: context?.query,
            genre: context?.filters?.select?.genre,
          });
          return [{ label: "Matched", options: [{ value: "t1", label: "Tag 1" }] }];
        },
        async getAuthor(authorId, page, cursor) {
          observedCursors.push(cursor);
          return {
            authorId,
            name: "Author",
            webUrl: `https://example.com/authors/${authorId}`,
            works: [],
            hasNextPage: false,
            nextCursor: cursor ? undefined : "author-c2",
          };
        },
        async getToc(_workId, page, cursor) {
          observedCursors.push(cursor);
          return {
            items: [{ id: `ch-${page}`, title: `Chapter ${page}`, isGroup: false }],
            page,
            hasNextPage: page === 1,
            nextCursor: page === 1 ? "toc-c2" : undefined,
          };
        },
        async getUserCollection(_collectionId, page, cursor) {
          observedCursors.push(cursor);
          return { items: [], page, hasNextPage: false, nextCursor: undefined };
        },
        onSettingsChanged(changedKeys) {
          observedSettingsChanges.push(changedKeys);
        },
      }),
    );

    const dispatch = globalThis.__aperireDispatch!;
    const filterGroups = JSON.parse(
      await dispatch(
        "getFilterOptions",
        JSON.stringify({
          scope: "search",
          fieldKey: "sub_tag",
          filters: { select: { genre: "fantasy" } },
          query: "dragon",
        }),
      ),
    );
    expect(filterGroups).toHaveLength(1);
    expect(observedFilterCalls).toEqual([
      { scope: "search", fieldKey: "sub_tag", query: "dragon", genre: "fantasy" },
    ]);

    const tocPage = JSON.parse(
      await dispatch("getToc", JSON.stringify({ workId: "w1", page: 1 })),
    );
    expect(tocPage).toMatchObject({ page: 1, hasNextPage: true, nextCursor: "toc-c2" });

    const tocPage2 = JSON.parse(
      await dispatch("getToc", JSON.stringify({ workId: "w1", page: 2, cursor: "toc-c2" })),
    );
    expect(tocPage2).toMatchObject({ page: 2, hasNextPage: false });

    await dispatch("getAuthor", JSON.stringify({ authorId: "a1", page: 2, cursor: "author-c2" }));
    await dispatch("getUserCollection", JSON.stringify({ collectionId: "fav", page: 2, cursor: "col-c2" }));
    expect(observedCursors).toEqual([undefined, "toc-c2", "author-c2", "col-c2"]);

    await dispatch("onSettingsChanged", JSON.stringify({ changedKeys: ["r18", "mirror"] }));
    expect(observedSettingsChanges).toEqual([["r18", "mirror"]]);

    expect(host.getSetting("r18")).toBeNull();
    expect(host.getSettings()).toEqual({});
    globalThis.__aperireBridge = {
      async fetch() {
        return "{}";
      },
      htmlSelectAll() {
        return "[]";
      },
      htmlSelectFirst() {
        return "null";
      },
      htmlCleanChapter(html: string) {
        return html;
      },
      storageGet() {
        return null;
      },
      storageSet() {},
      getSetting(key: string) {
        return key === "r18" ? "true" : null;
      },
      getSettings() {
        return JSON.stringify({ r18: "true", mirror: "jp" });
      },
      log() {},
    };
    expect(host.getSetting("r18")).toBe("true");
    expect(host.getSettings()).toEqual({ r18: "true", mirror: "jp" });
  });
});
