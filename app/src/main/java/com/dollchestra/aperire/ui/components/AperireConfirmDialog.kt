package com.dollchestra.aperire.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.ui.motion.MotionTokens
import com.dollchestra.aperire.ui.theme.ExpressiveShapes
import com.dollchestra.aperire.ui.theme.PillShape

/**
 * Aperire 统一确认/警示对话框组件。
 *
 * 遵循 Material 3 Expressive (MD3E) 设计规范：
 * - 采用 [ExpressiveShapes.extraLarge] (32dp) 超大圆角与 [MaterialTheme.colorScheme.surfaceContainerHigh] 高层级基底；
 * - 顶部图标升级为带容器底座的 [PillShape] 徽标，搭配 [MotionTokens.BouncyInteractiveFloat] 微弹性入场动效；
 * - 非破坏性确认操作采用柔和的 [MaterialTheme.colorScheme.primaryContainer] 色调填充按钮，破坏性操作自动切换为强警示 [MaterialTheme.colorScheme.error]；
 * - 次要操作采用平铺式 [TextButton]，形成主次分明的视觉焦点；
 * - 支持可选的内容插槽 [content]（如复选框、附加说明等）。
 *
 * @param title 对话框主标题文本
 * @param message 对话框正文描述内容
 * @param onConfirm 用户点击确认按钮时的业务回调
 * @param onDismiss 用户点击取消或轻触外部遮罩时的关闭回调
 * @param modifier 外部布局修饰符
 * @param icon 顶部徽标展示的矢量图标（[ImageVector]），为 null 时不展示徽标
 * @param isDestructive 当前操作是否具有破坏性/不可逆性（为 true 时切换为警示红色系）
 * @param confirmText 确认按钮文案（默认为“确定”）
 * @param dismissText 取消按钮文案（默认为“取消”）
 * @param content 预留的可选附加插槽 Composable 内容
 */
@Composable
fun AperireConfirmDialog(
    title: String,
    message: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    isDestructive: Boolean = false,
    confirmText: String = stringResource(R.string.action_confirm),
    dismissText: String = stringResource(R.string.action_cancel),
    content: (@Composable () -> Unit)? = null
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = icon?.let { imageVector ->
            {
                val scale = remember { Animatable(0.72f) }
                LaunchedEffect(Unit) {
                    scale.animateTo(
                        targetValue = 1f,
                        animationSpec = MotionTokens.BouncyInteractiveFloat
                    )
                }

                Surface(
                    shape = PillShape,
                    color = if (isDestructive) {
                        MaterialTheme.colorScheme.errorContainer
                    } else {
                        MaterialTheme.colorScheme.secondaryContainer
                    },
                    modifier = Modifier
                        .size(56.dp)
                        .graphicsLayer {
                            scaleX = scale.value
                            scaleY = scale.value
                        }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = imageVector,
                            contentDescription = null,
                            modifier = Modifier.size(28.dp),
                            tint = if (isDestructive) {
                                MaterialTheme.colorScheme.onErrorContainer
                            } else {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            }
                        )
                    }
                }
            }
        },
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                textAlign = if (icon != null) TextAlign.Center else TextAlign.Start,
                modifier = Modifier.fillMaxWidth()
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = if (icon != null) Alignment.CenterHorizontally else Alignment.Start
            ) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = if (icon != null) TextAlign.Center else TextAlign.Start
                )
                if (content != null) {
                    Spacer(modifier = Modifier.height(16.dp))
                    content()
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                shape = PillShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isDestructive) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primaryContainer
                    },
                    contentColor = if (isDestructive) {
                        MaterialTheme.colorScheme.onError
                    } else {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    }
                )
            ) {
                Text(
                    text = confirmText,
                    fontWeight = FontWeight.SemiBold
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                shape = PillShape
            ) {
                Text(
                    text = dismissText,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Medium
                )
            }
        },
        shape = ExpressiveShapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier
    )
}
