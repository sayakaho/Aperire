package com.dollchestra.aperire.ui.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/**
 * Material 3 Expressive (MD3E) 全局标准形状规范集合。
 */
val ExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

/** 胶囊药丸形状（全圆角）。 */
val PillShape = CircleShape

/** 基础卡片外壳大圆角形状（22dp）。 */
val CardShape = RoundedCornerShape(22.dp)

/** 悬浮控制坞大胶囊形状（36dp）。 */
val DockShape = RoundedCornerShape(36.dp)

/** 模态底部抽屉顶部大圆角形状（32dp）。 */
val SheetShape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)

/**
 * 悬浮导航坞几何度量常量。
 *
 * 导航坞独立覆盖于页面之上，需为其让位的浮动层（如提示气泡或底部内边距）
 * 统一引用此常量，避免局部副本计算失准。
 */
object DockMetrics {
    /** 导航坞标准物理高度。 */
    val Height = 58.dp

    /** 导航坞顶部与上方浮层之间的标准垂直间隙。 */
    val ContentGap = 12.dp

    /** 导航坞与屏幕左右边缘的水平留白。 */
    val HorizontalMargin = 12.dp
}

/**
 * 日本标准文库本（Bunkobon / A6 判）物理高宽黄金比例（1 : √2 ≈ 0.7071f）。
 */
const val BUNKOBON_ASPECT_RATIO = 1f / 1.41421356f

/**
 * 实体拟物化书籍轮廓：书脊（左侧）硬朗平直（2dp 微圆角），切口翻页（右侧）自然倒角（6dp 圆角）。
 */
val SkeuomorphicBookShape = RoundedCornerShape(
    topStart = 2.dp,
    bottomStart = 2.dp,
    topEnd = 6.dp,
    bottomEnd = 6.dp
)

/**
 * 现代扁平化书籍卡片轮廓：对称微圆角（6dp）。
 */
val FlatBookShape = RoundedCornerShape(6.dp)

/**
 * 根据是否开启拟物封面自适应匹配转场裁切形状。
 *
 * @param skeuomorphic 是否开启拟物化书脊模式
 * @return 匹配的书籍封面裁切形状 [RoundedCornerShape]
 */
fun bookCoverShape(skeuomorphic: Boolean): RoundedCornerShape =
    if (skeuomorphic) SkeuomorphicBookShape else FlatBookShape

