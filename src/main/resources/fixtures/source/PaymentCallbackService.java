package com.acme.pay.service;

import com.acme.pay.client.RiskControlClient;
import com.acme.pay.client.RiskVerifyResponse;
import com.acme.pay.domain.PaymentOrder;
import com.acme.pay.dto.CallbackRequest;
import com.acme.pay.dto.CallbackResult;
import com.acme.pay.repository.PaymentOrderRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/**
 * 支付渠道异步回调处理服务 (release v2.18.4, commit 9f3a2c1).
 */
@Service
public class PaymentCallbackService {

    private static final Logger log = LoggerFactory.getLogger(PaymentCallbackService.class);

    private final PaymentOrderRepository paymentOrderRepository;
    private final RiskControlClient riskControlClient;
    private final OrderEventPublisher orderEventPublisher;

    public PaymentCallbackService(
            PaymentOrderRepository paymentOrderRepository,
            RiskControlClient riskControlClient,
            OrderEventPublisher orderEventPublisher) {
        this.paymentOrderRepository = paymentOrderRepository;
        this.riskControlClient = riskControlClient;
        this.orderEventPublisher = orderEventPublisher;
    }

    /**
     * 处理第三方支付渠道异步通知。
     * 注意：v2.18.4 在事务方法内新增了同步风控 HTTP 调用，且未配置短超时。
     */
    @Transactional(rollbackFor = Exception.class)
    public CallbackResult handleCallback(CallbackRequest request) {
        log.info("Received callback for merchantOrderNo={} channel={}",
                request.merchantOrderNo(), request.channel());

        // 1. 幂等查询支付单（此时 Spring 已开启数据库事务并从 HikariPool-1 借走物理连接）
        PaymentOrder order = paymentOrderRepository
                .findByMerchantOrderNo(request.merchantOrderNo())
                .orElseThrow(() -> new IllegalArgumentException("Order not found"));

        if ("PAID".equals(order.getStatus())) {
            return CallbackResult.alreadyPaid(order.getOrderId());
        }

        // 2. [BUG-1] 在 @Transactional 事务块内部同步调用外部风控 HTTP 接口
        //    RiskControlClient 默认 readTimeout=30000ms，外部接口慢响应时直接长期占死数据库连接！
        RiskVerifyResponse riskResult = riskControlClient.verifyTransaction(
                order.getMerchantOrderNo(),
                order.getAmount(),
                request.clientIp()
        );
        if (!riskResult.passed()) {
            paymentOrderRepository.markRiskBlocked(order.getOrderId(), riskResult.reason());
            return CallbackResult.rejected(order.getOrderId(), riskResult.reason());
        }

        // 3. [BUG-2] v2.18.4 将主键条件改为按 merchant_order_no 更新，但表上缺少该列索引导致全表扫描锁表
        int updated = paymentOrderRepository.updateStatusByMerchantOrderNo(
                request.merchantOrderNo(),
                "PAID",
                request.channelTradeNo(),
                Instant.now()
        );
        if (updated == 0) {
            throw new IllegalStateException("Concurrent status update conflict");
        }

        orderEventPublisher.publishPaidEvent(order.getOrderId(), order.getMerchantOrderNo());
        return CallbackResult.success(order.getOrderId());
    }
}
