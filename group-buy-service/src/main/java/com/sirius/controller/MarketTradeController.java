package com.sirius.controller;

import com.alibaba.fastjson.JSON;
import com.sirius.common.enums.ResponseCode;
import com.sirius.common.exception.AppException;
import com.sirius.model.bo.TradeRefundBO;
import com.sirius.model.bo.TradeRefundResultBO;
import com.sirius.model.dto.request.LockMarketPayOrderRequestDTO;
import com.sirius.model.dto.request.RefundMarketPayOrderRequestDTO;
import com.sirius.model.dto.request.SettlementMarketPayOrderRequestDTO;
import com.sirius.model.dto.response.LockMarketPayOrderResponseDTO;
import com.sirius.model.dto.response.RefundMarketPayOrderResponseDTO;
import com.sirius.model.dto.response.Response;
import com.sirius.model.dto.response.SettlementMarketPayOrderResponseDTO;
import com.sirius.service.trade.ITradeRefundService;
import com.sirius.service.trade.ITradeService;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.web.bind.annotation.*;

import javax.annotation.Resource;

@Slf4j
@RestController
@CrossOrigin("*")
@RequestMapping("/api/v1/gbm/trade/")
public class MarketTradeController {

    @Resource
    private ITradeService tradeService;

    @Resource
    private ITradeRefundService tradeRefundService;

    @PostMapping("lock_market_pay_order")
    public Response<LockMarketPayOrderResponseDTO> lockMarketPayOrder(
            @RequestBody LockMarketPayOrderRequestDTO request) {
        try {
            LockMarketPayOrderResponseDTO result = tradeService.lockMarketPayOrder(request);
            return Response.<LockMarketPayOrderResponseDTO>builder()
                    .code(ResponseCode.SUCCESS.getCode())
                    .info(ResponseCode.SUCCESS.getInfo())
                    .data(result)
                    .build();
        } catch (AppException e) {
            return Response.<LockMarketPayOrderResponseDTO>builder()
                    .code(e.getCode())
                    .info(e.getInfo())
                    .build();
        } catch (Exception e) {
            log.error("营销交易锁单失败", e);
            return Response.<LockMarketPayOrderResponseDTO>builder()
                    .code(ResponseCode.UN_ERROR.getCode())
                    .info(ResponseCode.UN_ERROR.getInfo())
                    .build();
        }
    }

    @PostMapping("settlement_market_pay_order")
    public Response<SettlementMarketPayOrderResponseDTO> settlementMarketPayOrder(
            @RequestBody SettlementMarketPayOrderRequestDTO request) {
        try {
            SettlementMarketPayOrderResponseDTO result = tradeService.settlementMarketPayOrder(request);
            return Response.<SettlementMarketPayOrderResponseDTO>builder()
                    .code(ResponseCode.SUCCESS.getCode())
                    .info(ResponseCode.SUCCESS.getInfo())
                    .data(result)
                    .build();
        } catch (AppException e) {
            return Response.<SettlementMarketPayOrderResponseDTO>builder()
                    .code(e.getCode())
                    .info(e.getInfo())
                    .build();
        } catch (Exception e) {
            log.error("营销交易结算失败", e);
            return Response.<SettlementMarketPayOrderResponseDTO>builder()
                    .code(ResponseCode.UN_ERROR.getCode())
                    .info(ResponseCode.UN_ERROR.getInfo())
                    .build();
        }
    }

    /**
     * 营销拼团退单接口（面向商城等上游服务调用，不挂限流注解避免误伤合理重试与用户多单退单）。
     * DTO 仅在本方法跨界承接 HTTP 协议，调用服务层严格转为纯 BO。
     */
    @PostMapping("refund_market_pay_order")
    public Response<RefundMarketPayOrderResponseDTO> refundMarketPayOrder(
            @RequestBody RefundMarketPayOrderRequestDTO request) {
        if (request == null || StringUtils.isAnyBlank(
                request.getUserId(), request.getOutTradeNo(),
                request.getSource(), request.getChannel())) {
            return Response.<RefundMarketPayOrderResponseDTO>builder()
                    .code(ResponseCode.ILLEGAL_PARAMETER.getCode())
                    .info(ResponseCode.ILLEGAL_PARAMETER.getInfo())
                    .build();
        }

        try {
            log.info("营销拼团退单开始 userId:{} outTradeNo:{}", request.getUserId(), request.getOutTradeNo());

            TradeRefundResultBO result = tradeRefundService.refundOrder(TradeRefundBO.builder()
                    .userId(request.getUserId())
                    .outTradeNo(request.getOutTradeNo())
                    .source(request.getSource())
                    .channel(request.getChannel())
                    .build());

            TradeRefundResultBO.Behavior behavior = result.getBehavior();
            RefundMarketPayOrderResponseDTO responseDTO = RefundMarketPayOrderResponseDTO.builder()
                    .userId(result.getUserId())
                    .orderId(result.getOrderId())
                    .teamId(result.getTeamId())
                    .code(behavior != null ? behavior.getCode() : null)
                    .info(behavior != null ? behavior.getInfo() : null)
                    .build();

            Response<RefundMarketPayOrderResponseDTO> response = Response.<RefundMarketPayOrderResponseDTO>builder()
                    .code(ResponseCode.SUCCESS.getCode())
                    .info(ResponseCode.SUCCESS.getInfo())
                    .data(responseDTO)
                    .build();

            log.info("营销拼团退单完成 userId:{} outTradeNo:{} response:{}",
                    request.getUserId(), request.getOutTradeNo(), JSON.toJSONString(response));
            return response;
        } catch (AppException e) {
            log.warn("营销拼团退单业务异常 userId:{} request:{} code:{} info:{}",
                    request.getUserId(), JSON.toJSONString(request), e.getCode(), e.getInfo());
            return Response.<RefundMarketPayOrderResponseDTO>builder()
                    .code(e.getCode())
                    .info(e.getInfo())
                    .build();
        } catch (Exception e) {
            log.error("营销拼团退单失败 userId:{} request:{}",
                    request.getUserId(), JSON.toJSONString(request), e);
            return Response.<RefundMarketPayOrderResponseDTO>builder()
                    .code(ResponseCode.UN_ERROR.getCode())
                    .info(ResponseCode.UN_ERROR.getInfo())
                    .build();
        }
    }

}
