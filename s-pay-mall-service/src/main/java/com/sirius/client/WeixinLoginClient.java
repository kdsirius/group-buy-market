package com.sirius.client;

import com.google.common.cache.Cache;
import com.sirius.model.dto.request.WeixinQrCodeRequestDTO;
import com.sirius.model.dto.request.WeixinTemplateMessageDTO;
import com.sirius.model.dto.response.WeixinQrCodeResponseDTO;
import com.sirius.model.dto.response.WeixinTokenResponseDTO;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import retrofit2.Call;

import javax.annotation.Resource;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 微信登录客户端实现：把登录服务所需能力翻译成微信 HTTP 调用。
 */
@Service
public class WeixinLoginClient implements ILoginClient {

    @Value("${weixin.config.app-id}")
    private String appId;
    @Value("${weixin.config.app-secret}")
    private String appSecret;
    @Value("${weixin.config.template_id}")
    private String templateId;

    @Resource(name = "weixinAccessToken")
    private Cache<String, String> accessTokenCache;
    @Resource
    private IWeixinApiService weixinApiService;

    @Override
    public String createQrCodeTicket() throws IOException {
        // 兼容旧入口，但不再让所有请求使用同一个固定场景。
        return createQrCodeTicket(UUID.randomUUID().toString().replace("-", ""));
    }

    @Override
    public String createQrCodeTicket(String sceneStr) throws IOException {
        String accessToken = getAccessToken();
        WeixinQrCodeRequestDTO request = buildWeixinQrCodeRequest(sceneStr);
        Call<WeixinQrCodeResponseDTO> call = weixinApiService.createQrCode(accessToken, request);
        WeixinQrCodeResponseDTO response = call.execute().body();
        if (response == null || response.getTicket() == null) {
            throw new IOException("微信二维码接口返回为空");
        }
        return response.getTicket();
    }

    @Override
    public void sendLoginTemplate(String openid) throws IOException {
        String accessToken = getAccessToken();
        Map<String, Map<String, String>> data = new HashMap<>();
        WeixinTemplateMessageDTO.put(data, WeixinTemplateMessageDTO.TemplateKey.USER, openid);

        WeixinTemplateMessageDTO request = new WeixinTemplateMessageDTO(openid, templateId);
        request.setUrl("https://github.com/kdsirius");
        request.setData(data);
        weixinApiService.sendMessage(accessToken, request).execute();
    }

    /**
     * access_token 按 appId 缓存，过期后重新向微信申请。
     */
    private String getAccessToken() throws IOException {
        String accessToken = accessTokenCache.getIfPresent(appId);
        if (accessToken != null) {
            return accessToken;
        }
        Call<WeixinTokenResponseDTO> call = weixinApiService.getToken("client_credential", appId, appSecret);
        WeixinTokenResponseDTO response = call.execute().body();
        if (response == null || response.getAccess_token() == null) {
            throw new IOException("微信 access_token 接口返回为空");
        }
        accessTokenCache.put(appId, response.getAccess_token());
        return response.getAccess_token();
    }

    private WeixinQrCodeRequestDTO buildWeixinQrCodeRequest(String sceneStr) {
        WeixinQrCodeRequestDTO.ActionInfo.Scene scene = WeixinQrCodeRequestDTO.ActionInfo.Scene.builder()
                .scene_str(sceneStr)
                .build();
        WeixinQrCodeRequestDTO.ActionInfo info = WeixinQrCodeRequestDTO.ActionInfo.builder()
                .scene(scene)
                .build();
        return WeixinQrCodeRequestDTO.builder()
                .expire_seconds(60)
                .action_name(WeixinQrCodeRequestDTO.ActionNameTypeVO.QR_STR_SCENE.getCode())
                .action_info(info)
                .build();
    }

}
