package com.sirius.model.dto.request;

import lombok.Getter;
import lombok.Setter;

import java.util.HashMap;
import java.util.Map;

/** 登录成功模板消息请求。 */
@Getter
@Setter
public class WeixinTemplateMessageDTO {
    private String touser;
    private String template_id;
    private String url;
    private Map<String, Map<String, String>> data = new HashMap<>();

    public WeixinTemplateMessageDTO(String touser, String templateId) {
        this.touser = touser;
        this.template_id = templateId;
    }

    public static void put(Map<String, Map<String, String>> data,
                           TemplateKey key, String value) {
        Map<String, String> item = new HashMap<>();
        item.put("value", value);
        data.put(key.getCode(), item);
    }

    @Getter
    public enum TemplateKey {
        USER("user", "用户 ID");

        private final String code;
        private final String desc;

        TemplateKey(String code, String desc) {
            this.code = code;
            this.desc = desc;
        }
    }
}
