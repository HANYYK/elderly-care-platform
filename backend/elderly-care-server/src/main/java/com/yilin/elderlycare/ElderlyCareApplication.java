package com.yilin.elderlycare;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 颐邻云社区养老服务管理系统后端启动类
 */
@SpringBootApplication
@MapperScan("com.yilin.elderlycare.module.**.mapper")
public class ElderlyCareApplication {

    public static void main(String[] args) {
        SpringApplication.run(ElderlyCareApplication.class, args);
    }
}
