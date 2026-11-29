package com.sirius.service.auth;

import java.io.IOException;

public interface ILoginService {
    String createQrCodeTicket() throws Exception;
    String createQrCodeTicket(String sceneStr) throws Exception;
    String checkLogin(String ticket, String sceneStr);
    String checkLogin(String ticket);
    void saveLoginState(String ticket, String openid) throws IOException;
}
