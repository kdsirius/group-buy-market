package com.sirius.controller;

import com.sirius.common.enums.ResponseCode;
import com.sirius.model.dto.response.Response;
import com.sirius.wrench.dcc.core.DccConfigPublisher;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.annotation.Resource;

/**
 * @author Sirius
 * @description 动态配置管理入口（通过 common-wrench-starter 的 DccConfigPublisher 广播结构化变更事件）
 * @date 2026年09月21日 13:24
 */
@Slf4j
@RestController
@CrossOrigin
@RequestMapping("/api/v1/gbm/dcc")
public class DCCController {

    @Resource
    private DccConfigPublisher dccConfigPublisher;

    /**
     * 动态值变更入口：
     * curl "http://127.0.0.1:8091/api/v1/gbm/dcc/update_config?key=downgradeSwitch&value=1"
     * curl "http://127.0.0.1:8091/api/v1/gbm/dcc/update_config?key=cutRange&value=0"
     * curl "http://127.0.0.1:8091/api/v1/gbm/dcc/update_config?key=rateLimiterSwitch&value=close"
     * curl "http://127.0.0.1:8091/api/v1/gbm/dcc/update_config?key=rateLimiterSwitch&value=open"
     */
    @RequestMapping(value = "update_config", method = RequestMethod.GET)
    public Response<Boolean> updateConfig(@RequestParam String key, @RequestParam String value) {
        try {
            log.info("DCC 动态配置值变更 key:{} value:{}", key, value);
            dccConfigPublisher.publish(key, value);
            return Response.<Boolean>builder()
                    .code(ResponseCode.SUCCESS.getCode())
                    .info(ResponseCode.SUCCESS.getInfo())
                    .data(true)
                    .build();
        } catch (Exception e) {
            log.error("DCC 动态配置值变更失败 key:{} value:{}", key, value, e);
            return Response.<Boolean>builder()
                    .code(ResponseCode.UN_ERROR.getCode())
                    .info(ResponseCode.UN_ERROR.getInfo())
                    .data(false)
                    .build();
        }
    }
}
