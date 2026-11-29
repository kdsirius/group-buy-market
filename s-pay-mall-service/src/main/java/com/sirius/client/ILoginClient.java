package com.sirius.client;

import java.io.IOException;

/**
 * 微信登录客户端接口。业务层只声明需要什么能力，不依赖 HTTP、Retrofit 和微信 URL。
 */
public interface ILoginClient {

    /** @return 微信生成的二维码 ticket */
    String createQrCodeTicket() throws IOException;

    /** @param openid 扫码用户身份；副作用：向该用户发送登录成功模板消息 */
    void sendLoginTemplate(String openid) throws IOException;

    /**
     * @param sceneStr 本次二维码的字符串场景；不是可信用户身份
     * @return 微信二维码 ticket；副作用：向微信申请临时二维码
     */
    String createQrCodeTicket(String sceneStr) throws IOException;

}
