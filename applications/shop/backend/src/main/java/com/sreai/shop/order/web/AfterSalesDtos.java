package com.sreai.shop.order.web;

import com.sreai.shop.order.web.OrderDtos.OrderResponse;
import com.sreai.shop.order.web.OrderDtos.RefundResponse;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

public final class AfterSalesDtos {

    private AfterSalesDtos() {
    }

    public record ShipOrderRequest(
            @NotBlank(message = "物流公司不能为空")
            @Size(max = 60, message = "物流公司不超过 60 个字符")
            String carrier,
            @NotBlank(message = "物流单号不能为空")
            @Size(max = 100, message = "物流单号不超过 100 个字符")
            String trackingNo,
            @Size(max = 240, message = "物流备注不超过 240 个字符")
            String note) {
    }

    public record CreateRefundRequest(
            @NotBlank(message = "退款原因不能为空")
            @Size(max = 500, message = "退款原因不超过 500 个字符")
            String reason) {
    }

    public record SubmitReturnRequest(
            @NotBlank(message = "退货物流公司不能为空")
            @Size(max = 60, message = "退货物流公司不超过 60 个字符")
            String carrier,
            @NotBlank(message = "退货物流单号不能为空")
            @Size(max = 100, message = "退货物流单号不超过 100 个字符")
            String trackingNo,
            @Size(max = 240, message = "退货备注不超过 240 个字符")
            String note) {
    }

    public record ApproveRefundRequest(
            @Size(max = 500, message = "审核备注不超过 500 个字符")
            String note) {
    }

    public record RejectRefundRequest(
            @NotBlank(message = "驳回原因不能为空")
            @Size(max = 500, message = "驳回原因不超过 500 个字符")
            String note) {
    }

    public record ReceiveReturnRequest(
            @Size(max = 500, message = "入库备注不超过 500 个字符")
            String note) {
    }

    public record RefundActionResponse(
            OrderResponse order,
            RefundResponse refund) {
    }

    public record RefundPageResponse(
            List<RefundResponse> items,
            int page,
            int size,
            long totalElements,
            int totalPages) {
    }
}
