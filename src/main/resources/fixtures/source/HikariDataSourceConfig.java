package com.acme.pay.config;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import javax.sql.DataSource;

/**
 * 支付服务 HikariCP 数据源配置。
 */
@Configuration
public class HikariDataSourceConfig {

    @Bean
    public DataSource dataSource() {
        HikariConfig config = new HikariConfig();
        config.setPoolName("HikariPool-1");
        config.setJdbcUrl("jdbc:mysql://mysql-pay-prod.internal:3306/payment_db?useSSL=false");
        config.setMaximumPoolSize(20);
        config.setMinimumIdle(5);
        // 获取连接等待超时 3000ms，当活跃连接全部被长事务占用时快速抛出 SQLTransientConnectionException
        config.setConnectionTimeout(3000);
        config.setIdleTimeout(600000);
        config.setMaxLifetime(1800000);
        // 未开启连接泄漏检测（0 表示关闭）
        config.setLeakDetectionThreshold(0);
        return new HikariDataSource(config);
    }
}
