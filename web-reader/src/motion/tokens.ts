/**
 * Web Reader 动效物理令牌与常量契约。
 *
 * 职责与业务边界：
 * - 定义章节切入、分页滑动与呼吸淡入的缓动曲线（Easing）与标准物理时长；
 * - 导出严格对齐 Android Compose Spring 的临界阻尼弹簧物理常数；
 * - 导出严格对齐 Native DampedOverscrollMath 的 72dp 边界阻尼物理常数。
 */

/**
 * 章节切入过渡动效配置选项。
 */
export interface TransitionOptions {
    /** 动效持续物理时长（毫秒） */
    duration?: number;
    /** CSS 缓动插值函数曲线 */
    easing?: string;
    /** 动效呈现模式（微滑入 / 呼吸淡入 / 无动效） */
    mode?: 'subtle-slide' | 'fade' | 'none';
}

/**
 * 章节级切换基础动效令牌（Material 3 Expressive 规范）。
 */
export const MotionTokens = {
    /** Material 3 Expressive 强调减速曲线（自然物理减速） */
    EmphasizedDecelerate: 'cubic-bezier(0.05, 0.7, 0.1, 1.0)',
    /** 标准减速曲线 */
    StandardDecelerate: 'cubic-bezier(0.0, 0.0, 0.2, 1.0)',
    /** 换章默认轻快时长（220ms） */
    DefaultDuration: 220,
};

/**
 * 页面级翻页与吸附动效令牌。
 */
export const PageMotionTokens = {
    /** 强调减速吸附曲线 */
    EmphasizedDecelerate: 'cubic-bezier(0.05, 0.7, 0.1, 1.0)',
    /** 弹簧回弹曲线 */
    SpringBack: 'cubic-bezier(0.2, 0.8, 0.2, 1.0)',
    /** 页面滑动默认时长（毫秒） */
    DefaultPageDuration: 200,
    /** 呼吸淡入时长（毫秒） */
    FadeDuration: 160,
};

/**
 * 垂直阅读模式 RAF 临界阻尼弹簧数值积分物理常数。
 *
 * 严格对齐 Compose [Spring.StiffnessMediumLow] (k ≈ 180)
 * 与 [Spring.DampingRatioNoBouncy] (ζ = 1.0, c = 2*sqrt(k) ≈ 26.83)。
 */
export const SpringPhysicsTokens = {
    /** 弹簧刚度（对应 Compose Spring.StiffnessMediumLow） */
    Stiffness: 180,
    /** 临界阻尼系数 c = 2 * sqrt(180) ≈ 26.83 */
    Damping: 26.83,
    /** 物理积分最高瞬时速度上限（px/s） */
    MaxVelocity: 3600,
    /** 静止停振速度阈值（px/s） */
    RestVelocityThreshold: 25,
    /** 静止停振位移阈值（px） */
    RestDistanceThreshold: 1.0,
};

/**
 * 72dp 边界阻尼物理常数。
 *
 * 与 Native [DampedOverscrollMath] 保持 100% 物理一致。
 */
export const DampedOverscrollTokens = {
    /** 默认阻尼触发阈值（dp） */
    ThresholdDp: 72,
    /** 粘滞过冲夹紧系数（120%） */
    MaxPullFactor: 1.20,
    /** 最大进度上限（1.20x） */
    MaxProgress: 1.20,
    /** 摩擦力下限（最低 0.15） */
    MinFriction: 0.15,
    /** 阻尼线性衰减区间放大系数 */
    DecayRangeFactor: 1.50,
};


