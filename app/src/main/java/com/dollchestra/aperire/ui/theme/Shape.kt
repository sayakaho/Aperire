package com.dollchestra.aperire.ui.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

val ExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

val PillShape = CircleShape
val CardShape = RoundedCornerShape(22.dp)
val DockShape = RoundedCornerShape(36.dp)
val SheetShape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)

/**
 * 悬浮导航坞的几何度量。
 *
 * 导航坞由主界面独立叠加在页面之上，页面无法通过布局测量获知其占位，
 * 因此凡需为其让位的浮层（如提示条）统一引用此令牌，避免尺寸副本失准。
 */
object DockMetrics {
    val Height = 58.dp

    /** 导航坞顶部与上方浮层之间的标准间隙 */
    val ContentGap = 12.dp

    /** 导航坞与屏幕左右边缘的水平留白 */
    val HorizontalMargin = 12.dp

    /** 导航坞与底部安全区之间无额外留白，安全区由调用方自行计算 */
}

/**
 * 日本标准文库本 (Bunkobon / A6 判) 比例: 1 : √2 ≈ 0.7071f
 */
const val BUNKOBON_ASPECT_RATIO = 1f / 1.41421356f

/**
 * 实体拟物化书籍轮廓：书脊（左侧）平直硬朗（2dp微圆角），切口翻页（右侧）自然倒角（6dp圆角）
 */
val SkeuomorphicBookShape = RoundedCornerShape(
    topStart = 2.dp,
    bottomStart = 2.dp,
    topEnd = 6.dp,
    bottomEnd = 6.dp
)

/**
 * 现代扁平化书籍卡片轮廓：对称微圆角 (6dp)
 */
val FlatBookShape = RoundedCornerShape(6.dp)

/**
 * 根据是否开启拟物封面自适应匹配转场裁切形状
 */
fun bookCoverShape(skeuomorphic: Boolean): RoundedCornerShape =
    if (skeuomorphic) SkeuomorphicBookShape else FlatBookShape

