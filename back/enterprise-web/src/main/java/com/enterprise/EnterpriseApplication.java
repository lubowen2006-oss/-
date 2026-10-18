package com.enterprise;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;

@SpringBootApplication
@MapperScan("com.enterprise.mapper")
public class EnterpriseApplication {

    public static void main(String[] args) {
        SpringApplication.run(EnterpriseApplication.class, args);
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onStartupSuccess() {
        System.out.println();
        System.out.println("========================================");
        System.out.println("  企业后台管理系统后端启动成功！");
        System.out.println("========================================");
        System.out.println();
    }
}
