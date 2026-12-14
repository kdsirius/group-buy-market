package com.sirius.wrench.dcc.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 动态配置中心字段标记注解。
 * <p>
 * 用法示例：{@code @DCCValue("downgradeSwitch:0")}，格式为「配置键:默认值」。
 * 应用启动时若 Redis 尚无该配置键则写入默认值，否则回填 Redis 中的最新值；
 * 运行期间通过 Redis Pub/Sub 广播新值时自动反射热更新字段。
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
@Documented
public @interface DCCValue {

    /**
     * 配置项声明，格式为 "configKey:defaultValue"（必须提供默认值，避免启动期配置缺失）。
     */
    String value() default "";
}
