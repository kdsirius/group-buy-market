package com.sirius.model.dto.request;

import lombok.*;

/**
 * 微信临时二维码请求。
 */
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class WeixinQrCodeRequestDTO {
    private int expire_seconds;
    private String action_name;
    private ActionInfo action_info;

    @Data
    @Builder
    @AllArgsConstructor
    @NoArgsConstructor
    public static class ActionInfo {
        private Scene scene;

        @Data
        @Builder
        @AllArgsConstructor
        @NoArgsConstructor
        public static class Scene {
            private int scene_id;
            private String scene_str;
        }
    }

    @Getter
    @AllArgsConstructor
    @NoArgsConstructor
    public enum ActionNameTypeVO {
        QR_SCENE("QR_SCENE", "临时整型参数"),
        QR_STR_SCENE("QR_STR_SCENE", "临时字符串参数"),
        QR_LIMIT_SCENE("QR_LIMIT_SCENE", "永久整型参数"),
        QR_LIMIT_STR_SCENE("QR_LIMIT_STR_SCENE", "永久字符串参数");

        private String code;
        private String info;
    }
}
