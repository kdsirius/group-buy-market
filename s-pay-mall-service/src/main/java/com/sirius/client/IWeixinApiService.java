package com.sirius.client;

import com.sirius.model.dto.request.WeixinQrCodeRequestDTO;
import com.sirius.model.dto.response.WeixinQrCodeResponseDTO;
import com.sirius.model.dto.request.WeixinTemplateMessageDTO;
import com.sirius.model.dto.response.WeixinTokenResponseDTO;
import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.GET;
import retrofit2.http.POST;
import retrofit2.http.Query;

/** 微信公众号开放 API 的 HTTP 映射。 */
public interface IWeixinApiService {


    @GET("cgi-bin/token")
    Call<WeixinTokenResponseDTO> getToken(@Query("grant_type") String grantType,
                                          @Query("appid") String appId,
                                          @Query("secret") String appSecret);

    @POST("cgi-bin/qrcode/create")
    Call<WeixinQrCodeResponseDTO> createQrCode(@Query("access_token") String accessToken,
                                               @Body WeixinQrCodeRequestDTO request);

    @POST("cgi-bin/message/template/send")
    Call<Void> sendMessage(@Query("access_token") String accessToken,
                           @Body WeixinTemplateMessageDTO request);
}
