package com.queueless.configuration.service;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.queueless.common.error.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.util.Map;
import java.util.UUID;

@Service
public class QrCodeService {

    private final String publicAppUrl;
    private final ConfigurationService configurationService;

    public QrCodeService(
            @Value("${app.public-app-url}") String publicAppUrl,
            ConfigurationService configurationService) {
        this.publicAppUrl = publicAppUrl.replaceAll("/+$", "");
        this.configurationService = configurationService;
    }

    public String publicServiceUrl(UUID serviceId) {
        return publicAppUrl + "/services/" + serviceId;
    }

    public byte[] generateServiceQrPng(UUID serviceId, int size) {
        // Verify service exists
        configurationService.getService(serviceId);
        int clamped = Math.max(160, Math.min(size, 640));
        String url = publicServiceUrl(serviceId);
        try {
            QRCodeWriter writer = new QRCodeWriter();
            BitMatrix matrix = writer.encode(
                    url,
                    BarcodeFormat.QR_CODE,
                    clamped,
                    clamped,
                    Map.of(EncodeHintType.MARGIN, 1));
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            MatrixToImageWriter.writeToStream(matrix, "PNG", out);
            return out.toByteArray();
        } catch (Exception ex) {
            throw ApiException.badRequest("QR_GENERATION_FAILED", "Could not generate QR code.");
        }
    }
}
