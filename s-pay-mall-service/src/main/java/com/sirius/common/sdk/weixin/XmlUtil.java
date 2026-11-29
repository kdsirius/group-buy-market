package com.sirius.common.sdk.weixin;

import com.thoughtworks.xstream.XStream;
import com.thoughtworks.xstream.core.util.QuickWriter;
import com.thoughtworks.xstream.io.HierarchicalStreamWriter;
import com.thoughtworks.xstream.io.xml.DomDriver;
import com.thoughtworks.xstream.io.xml.PrettyPrintWriter;
import com.thoughtworks.xstream.io.xml.XppDriver;
import com.thoughtworks.xstream.security.AnyTypePermission;
import org.apache.commons.lang3.StringUtils;

import java.io.Writer;

/**
 * 微信 XML 消息与 Java 对象互转工具（XStream 封装）。
 * 口径：
 * - xmlToBean：微信 POST 的 XML 报文 → MessageTextEntity；
 * - beanToXml：响应对象 → 微信要求的 XML（文本节点包 CDATA，纯数字除外）。
 */
public class XmlUtil {
    /**
     * 定制 XStream：所有文本节点加 CDATA 包裹（纯数字不加）。
     * 微信对消息内容里的特殊字符（&、<、emoji）敏感，CDATA 是官方推荐的转义方式。
     */
    private static XStream getMyXStream() {
        return new XStream(new XppDriver() {
            @Override
            public HierarchicalStreamWriter createWriter(Writer out) {
                return new PrettyPrintWriter(out) {
                    // 对所有xml节点都增加CDATA标记
                    boolean cdata = true;

                    @Override
                    protected void writeText(QuickWriter writer, String text) {
                        if (cdata && !StringUtils.isNumeric(text)) {
                            writer.write("<![CDATA[");
                            writer.write(text);
                            writer.write("]]>");
                        } else {
                            writer.write(text);
                        }
                    }
                };
            }
        });
    }

    /**
     * bean 转成微信的 xml 消息格式。
     *
     * @param object 待转换对象（类上须有 @XStreamAlias("xml")）
     * @return xml 字符串；转换结果为空时返回 null
     */
    public static String beanToXml(Object object) {
        XStream xStream = getMyXStream();
        xStream.alias("xml", object.getClass());
        xStream.processAnnotations(object.getClass());
        String xml = xStream.toXML(object);
        if (!StringUtils.isEmpty(xml)) {
            return xml;
        } else {
            return null;
        }
    }

    /**
     * xml 转成 bean（泛型方法，由调用方 target 类型决定返回类型）。
     * 安全口径：只允许反序列化目标类自身（XStream 历史上有反序列化漏洞，allowTypes 白名单是必要的）。
     */
    public static <T> T xmlToBean(String resultXml, Class clazz) {
        XStream stream = new XStream(new DomDriver());
        stream.addPermission(AnyTypePermission.ANY);
        XStream.setupDefaultSecurity(stream);
        stream.allowTypes(new Class[]{clazz});
        stream.processAnnotations(new Class[]{clazz});
        stream.setMode(XStream.NO_REFERENCES);
        stream.alias("xml", clazz);
        return (T) stream.fromXML(resultXml);
    }
}
