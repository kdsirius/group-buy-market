package com.sirius.service.auth.impl;

import com.google.common.cache.Cache;
import com.sirius.client.ILoginClient;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.io.IOException;

/**
 * 微信登录服务。只编排登录状态，不直接调用微信 SDK。
 */
@Service
public class WeixinLoginServiceImpl implements com.sirius.service.auth.ILoginService {

    @Resource
    private ILoginClient loginClient;

    @Resource(name = "qrCodeSceneTicket")
    private Cache<String, String> qrCodeSceneTicket;

    /**
     * ticket -> openid，进程内临时登录态
     */
    @Resource(name = "openidToken")
    private Cache<String, String> openidToken;

    public String createQrCodeTicket() throws Exception {
        return loginClient.createQrCodeTicket();
    }

    public String createQrCodeTicket(String sceneStr) throws Exception {
        // 限定本节接受的场景字符和长度，拒绝空值，不把参数校验等同于认证。
        if (sceneStr == null || !sceneStr.matches("[A-Za-z0-9_-]{1,64}")) {
            throw new IllegalArgumentException("二维码场景参数非法");
        }
        String ticket = loginClient.createQrCodeTicket(sceneStr);
        if (ticket == null || ticket.trim().isEmpty()) {
            throw new IOException("微信未返回有效二维码ticket");
        }
        // 微信成功返回后才建立绑定；同场景重新取码，以最后写入的为准。
        qrCodeSceneTicket.put(sceneStr, ticket);
        return ticket;
    }

    public String checkLogin(String ticket, String sceneStr) {
        if (ticket == null || ticket.trim().isEmpty()
                || sceneStr == null || !sceneStr.matches("[A-Za-z0-9_-]{1,64}")) {
            return null;
        }
        String boundTicket = qrCodeSceneTicket.getIfPresent(sceneStr);
        if (!ticket.equals(boundTicket)) {
            return null;
        }
        // 绑定正确仍不代表扫码完成，必须继续查微信回调写入的结果。
        return checkLogin(ticket);
    }

    public String checkLogin(String ticket) {
        return openidToken.getIfPresent(ticket);
    }

    public void saveLoginState(String ticket, String openid) throws IOException {
        openidToken.put(ticket, openid);
        loginClient.sendLoginTemplate(openid);
    }
}
