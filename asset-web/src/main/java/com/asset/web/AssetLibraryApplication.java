package com.asset.web;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 唯一启动类，仅在接入层。scanBasePackages 覆盖三个模块的 com.asset 根包。
 */
@SpringBootApplication(scanBasePackages = "com.asset")
@MapperScan("com.asset.dao.mapper")
public class AssetLibraryApplication {

    /** 启动入口；仅接入层打可执行 jar，biz / dao 为普通 jar */
    public static void main(String[] args) {
        SpringApplication.run(AssetLibraryApplication.class, args);
    }
}
