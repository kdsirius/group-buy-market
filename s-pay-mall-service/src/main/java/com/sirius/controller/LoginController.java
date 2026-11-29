package com.sirius.controller;

import com.sirius.model.dto.response.Response;
import com.sirius.service.auth.ILoginService;
import com.sirius.common.enums.ResponseCode;
import org.apache.commons.lang3.StringUtils;
import org.springframework.web.bind.annotation.*;

import javax.annotation.Resource;

/**
 * 登录 HTTP 入口：只做协议转换，不写二维码和缓存业务。
 */
@RestController
@CrossOrigin("*")
@RequestMapping("/api/v1/login/")
public class LoginController {
    @Resource
    private ILoginService loginService;


    @GetMapping("weixin_qrcode_ticket")
    public Response<String> weixinQrCodeTicket() {
        try {
            return Response.<String>builder()
                    .code(ResponseCode.SUCCESS.getCode())
                    .info(ResponseCode.SUCCESS.getInfo())
                    .data(loginService.createQrCodeTicket())
                    .build();
        } catch (Exception e) {
            return Response.<String>builder()
                    .code(ResponseCode.UN_ERROR.getCode())
                    .info(ResponseCode.UN_ERROR.getInfo())
                    .build();
        }
    }

    /**
     * 新取码入口：校验场景后由领域服务申请并绑定ticket。
     */

    @GetMapping("weixin_qrcode_ticket_scene")
    public Response<String> weixinQrCodeTicket(@RequestParam("sceneStr") String sceneStr) {
        try {
            return Response.<String>builder()
                    .code(ResponseCode.SUCCESS.getCode())
                    .info(ResponseCode.SUCCESS.getInfo())
                    .data(loginService.createQrCodeTicket(sceneStr))
                    .build();
        } catch (IllegalArgumentException e) {
            return Response.<String>builder()
                    .code(ResponseCode.ILLEGAL_PARAMETER.getCode())
                    .info(ResponseCode.ILLEGAL_PARAMETER.getInfo())
                    .build();
        } catch (Exception e) {
            return Response.<String>builder()
                    .code(ResponseCode.UN_ERROR.getCode())
                    .info(ResponseCode.UN_ERROR.getInfo())
                    .build();
        }
    }

    /**
     * 新轮询入口：不区分尚未扫码与绑定不符，统一返回未登录。
     */
    @GetMapping("check_login_scene")
    public Response<String> checkLogin(@RequestParam("ticket") String ticket,
                                       @RequestParam("sceneStr") String sceneStr) {
        try {
            String openId = loginService.checkLogin(ticket, sceneStr);
            if (StringUtils.isBlank(openId)) {
                return Response.<String>builder()
                        .code(ResponseCode.NO_LOGIN.getCode())
                        .info(ResponseCode.NO_LOGIN.getInfo())
                        .build();
            }
            return Response.<String>builder()
                    .code(ResponseCode.SUCCESS.getCode())
                    .info(ResponseCode.SUCCESS.getInfo())
                    .data(openId)
                    .build();
        } catch (Exception e) {
            return Response.<String>builder()
                    .code(ResponseCode.UN_ERROR.getCode())
                    .info(ResponseCode.UN_ERROR.getInfo())
                    .build();
        }
    }

    @GetMapping("check_login")
    public Response<String> checkLogin(String ticket) {
        try {
            String openId = loginService.checkLogin(ticket);
            if (StringUtils.isBlank(openId)) {
                return Response.<String>builder()
                        .code(ResponseCode.NO_LOGIN.getCode())
                        .info(ResponseCode.NO_LOGIN.getInfo())
                        .build();
            }
            return Response.<String>builder()
                    .code(ResponseCode.SUCCESS.getCode())
                    .info(ResponseCode.SUCCESS.getInfo())
                    .data(openId)
                    .build();
        } catch (Exception e) {
            return Response.<String>builder()
                    .code(ResponseCode.UN_ERROR.getCode())
                    .info(ResponseCode.UN_ERROR.getInfo())
                    .build();
        }
    }
}
