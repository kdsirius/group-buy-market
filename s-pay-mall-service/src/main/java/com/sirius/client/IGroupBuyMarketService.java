package com.sirius.client;

import com.sirius.model.dto.request.LockMarketPayOrderRequestDTO;
import com.sirius.model.dto.request.RefundMarketPayOrderRequestDTO;
import com.sirius.model.dto.request.SettlementMarketPayOrderRequestDTO;
import com.sirius.model.dto.response.LockMarketPayOrderResponseDTO;
import com.sirius.model.dto.response.RefundMarketPayOrderResponseDTO;
import com.sirius.model.dto.response.SettlementMarketPayOrderResponseDTO;
import com.sirius.model.dto.response.Response;
import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.POST;

/**
 * 拼团 HTTP 契约，具体网络执行由基础设施适配器负责。
 */
public interface IGroupBuyMarketService {

    /** 锁团并确定金额；outTradeNo是商城订单号。 */
    @POST("api/v1/gbm/trade/lock_market_pay_order")
    Call<Response<LockMarketPayOrderResponseDTO>> lockMarketPayOrder(@Body LockMarketPayOrderRequestDTO request);

    /** 推进单笔结算，不保证整团已完成。 */
    @POST("api/v1/gbm/trade/settlement_market_pay_order")
    Call<Response<SettlementMarketPayOrderResponseDTO>> settlementMarketPayOrder(
            @Body SettlementMarketPayOrderRequestDTO request);

    /** 营销拼团退单；兼容首次成功（success）与幂等重入（repeat）。 */
    @POST("api/v1/gbm/trade/refund_market_pay_order")
    Call<Response<RefundMarketPayOrderResponseDTO>> refundMarketPayOrder(
            @Body RefundMarketPayOrderRequestDTO request);
}
