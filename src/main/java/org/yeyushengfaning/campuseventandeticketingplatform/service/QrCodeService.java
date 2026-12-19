package org.yeyushengfaning.campuseventandeticketingplatform.service;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.yeyushengfaning.campuseventandeticketingplatform.common.BizException;
import org.yeyushengfaning.campuseventandeticketingplatform.common.ErrorCode;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.Map;

/**
 * 电子票二维码：内容 = 固定前缀 + 随机票号 + HMAC-SHA256 签名，不包含任何用户个人信息。
 */
@Service
public class QrCodeService {

    /** 二维码内容固定前缀，用于识别是否为本平台电子票 */
    public static final String PREFIX = "CAMPUS-TICKET:";
    private static final String HMAC_ALGO = "HmacSHA256";

    private final byte[] secretBytes;

    /**
     * 注入并保存二维码签名密钥（来自配置 app.qr.secret）。
     *
     * @param secret HMAC 签名密钥
     */
    public QrCodeService(@Value("${app.qr.secret}") String secret) {
        this.secretBytes = secret.getBytes(StandardCharsets.UTF_8);
    }

    /**
     * 对票号计算 HMAC-SHA256 签名，并以 URL 安全的 Base64（去掉末尾填充）编码返回。
     *
     * @param ticketNo 电子票号
     * @return 签名字符串
     * @throws IllegalStateException 签名算法不可用时抛出
     */
    public String sign(String ticketNo) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGO);
            mac.init(new SecretKeySpec(secretBytes, HMAC_ALGO));
            byte[] sig = mac.doFinal(ticketNo.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(sig);
        } catch (Exception e) {
            throw new IllegalStateException("无法生成票码签名", e);
        }
    }

    /**
     * 生成写入二维码的内容。
     */
    public String qrContent(String ticketNo) {
        return PREFIX + ticketNo + "." + sign(ticketNo);
    }

    /**
     * 校验二维码内容并返回票号；签名不匹配或格式非法抛 TICKET_INVALID。
     */
    public String verifyAndExtractTicketNo(String qrContent) {
        if (qrContent == null) {
            throw new BizException(ErrorCode.TICKET_INVALID);
        }
        String content = qrContent.strip();
        // 校验固定前缀
        if (!content.startsWith(PREFIX)) {
            throw new BizException(ErrorCode.TICKET_INVALID, "二维码不是本平台的电子票");
        }
        String payload = content.substring(PREFIX.length());
        // 票号与签名之间用最后一个 '.' 分隔（票号自身不含 '.'，签名是 Base64URL）
        int dot = payload.lastIndexOf('.');
        if (dot <= 0 || dot == payload.length() - 1) {
            throw new BizException(ErrorCode.TICKET_INVALID, "票码格式不正确");
        }
        String ticketNo = payload.substring(0, dot);
        String sig = payload.substring(dot + 1);
        String expected = sign(ticketNo);
        // 使用常量时间比较，降低签名被逐字节试探的风险
        boolean match = MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8), sig.getBytes(StandardCharsets.UTF_8));
        if (!match) {
            throw new BizException(ErrorCode.TICKET_INVALID, "票码签名校验失败");
        }
        return ticketNo;
    }

    /**
     * 生成二维码 PNG 的 data URL（base64）。
     */
    public String qrImageDataUrl(String content) {
        try {
            QRCodeWriter writer = new QRCodeWriter();
            // M 级纠错 + 1 模块留白，260x260 像素，适合手机屏幕展示与现场扫码
            Map<EncodeHintType, Object> hints = Map.of(
                    EncodeHintType.CHARACTER_SET, "UTF-8",
                    EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M,
                    EncodeHintType.MARGIN, 1);
            BitMatrix matrix = writer.encode(content, BarcodeFormat.QR_CODE, 260, 260, hints);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            MatrixToImageWriter.writeToStream(matrix, "PNG", out);
            return "data:image/png;base64," + Base64.getEncoder().encodeToString(out.toByteArray());
        } catch (Exception e) {
            throw new IllegalStateException("生成二维码图片失败", e);
        }
    }
}
