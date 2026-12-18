package com.sirius;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 启动入口。放在 com.sirius 根包：组件扫描默认扫本包及子包，
 * 六模块的类全在这棵包树下，一个注解全装配。
 */
@EnableScheduling
@SpringBootApplication
public class SPayMallApplication {
    public static void main(String[] args) {
        SpringApplication.run(SPayMallApplication.class, args);
    }
}
