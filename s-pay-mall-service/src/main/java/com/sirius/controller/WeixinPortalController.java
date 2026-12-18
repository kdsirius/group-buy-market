package com.sirius.controller;

import com.sirius.service.auth.ILoginService;
import com.sirius.common.sdk.weixin.MessageTextEntity;
import com.sirius.common.sdk.weixin.SignatureUtil;
import com.sirius.common.sdk.weixin.XmlUtil;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;

import javax.annotation.Resource;

/**
 * 微信公众号门户：验签（GET）+ 消息接收回复（POST）共用 /receive 路径。
 * 微信服务器约定：GET 用于开发者验证服务器有效性，POST 用于推送用户消息/事件。
 */
@Slf4j
@RestController
@CrossOrigin("*")
@RequestMapping("/api/v1/weixin/portal/")
public class WeixinPortalController {
    /**
     * 公众号原始 ID（回复消息时的 FromUserName，来自测试号页面）
     */
    @Value("${weixin.config.originalid}")
    private String originalid;
    /**
     * 验签口令（与微信公众平台接口配置里填的一致，永不上网传输）
     */
    @Value("${weixin.config.token}")
    private String token;

    @Resource
    private ILoginService loginService;

    /**
     * 服务器有效性验证（微信"提交接口配置"时触发一次）。
     * 口径：验签通过必须原样返回 echostr，微信以收到 echostr 判定配置成功；验签失败返回 null（微信显示配置失败）。
     */
    @GetMapping(value = "receive", produces = "text/plain;charset=utf-8")
    public String validate(@RequestParam(value = "signature", required = false) String signature,
                           @RequestParam(value = "timestamp", required = false) String timestamp,
                           @RequestParam(value = "nonce", required = false) String nonce,
                           @RequestParam(value = "echostr", required = false) String echostr) {
        try {
            log.info("微信公众号验签信息开始 [{}, {}, {}, {}]", signature, timestamp, nonce, echostr);
            // 四参数任一为空直接判非法（微信不会发空参数，出现即非微信来源）
            if (StringUtils.isAnyBlank(signature, timestamp, nonce, echostr)) {
                throw new IllegalArgumentException("请求参数非法，请核实!");
            }
            boolean check = SignatureUtil.check(token, signature, timestamp, nonce);
            log.info("微信公众号验签信息完成 check：{}", check);
            if (!check) {
                return null;
            }
            return echostr;
        } catch (Exception e) {
            log.error("微信公众号验签信息失败 [{}, {}, {}, {}]", signature, timestamp, nonce, echostr, e);
            return null;
        }
    }

    /**
     * 接收微信推送的用户消息（text/event...）并自动回复。
     * 口径：入参 request body 是 XML 报文；openid 是查询参数（微信放在 URL 而非报文里）；
     * 返回值即回复给用户的消息（XML），返回空串表示不回复。
     */
    @PostMapping(value = "receive", produces = "application/xml; charset=UTF-8")
    public String post(@RequestBody String requestBody,
                       @RequestParam("signature") String signature,
                       @RequestParam("timestamp") String timestamp,
                       @RequestParam("nonce") String nonce,
                       @RequestParam("openid") String openid,
                       @RequestParam(name = "encrypt_type", required = false) String encType,
                       @RequestParam(name = "msg_signature", required = false) String msgSignature) {
        try {
            log.info("接收微信公众号信息请求{}开始 {}", openid, requestBody);
            if (!SignatureUtil.check(token, signature, timestamp, nonce)) {
                return "";
            }

            // 消息转换：XML 报文 → 协议实体
            MessageTextEntity message = XmlUtil.xmlToBean(requestBody, MessageTextEntity.class);
            if ("event".equals(message.getMsgType()) && "SCAN".equals(message.getEvent())) {
                loginService.saveLoginState(message.getTicket(), openid);
                return buildMessageTextEntity(openid, "登录成功");
            }

            // 本节只做"复读机"回复；3-3 在这里加 SCAN 事件分支
            return buildMessageTextEntity(openid, "你好，" + message.getContent());
        } catch (Exception e) {
            log.error("接收微信公众号信息请求{}失败 {}", openid, requestBody, e);
            return "";
        }
    }

    /**
     * 组装一条文本回复：方向是 我(originalid) → 用户(openid)，别反
     */
    private String buildMessageTextEntity(String openid, String content) {
        MessageTextEntity res = new MessageTextEntity();
        // 公众号分配的ID
        res.setFromUserName(originalid);
        res.setToUserName(openid);
        res.setCreateTime(String.valueOf(System.currentTimeMillis() / 1000L));
        res.setMsgType("text");
        res.setContent(content);
        return XmlUtil.beanToXml(res);
    }
}
