package com.inmobiliaria.property_service.service;

import com.inmobiliaria.property_service.domain.PropertyDocument;
import com.itextpdf.html2pdf.ConverterProperties;
import com.itextpdf.html2pdf.HtmlConverter;
import com.itextpdf.html2pdf.resolver.font.DefaultFontProvider;
import com.itextpdf.kernel.events.PdfDocumentEvent;
import com.itextpdf.kernel.geom.PageSize;
import com.itextpdf.kernel.pdf.PdfDocument;
import com.itextpdf.kernel.pdf.PdfWriter;
import com.itextpdf.layout.font.FontProvider;
import java.io.ByteArrayOutputStream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;

@Service
@RequiredArgsConstructor
public class PdfGenerationService {

  private final TemplateEngine templateEngine;

  public byte[] generatePropertyPdf(
      PropertyDocument property,
      String qrBase64,
      String mainImageBase64,
      String agentName,
      String agentEmail,
      String agentPhone,
      String formattedPrice)
      throws Exception {

    Context context = new Context();
    context.setVariable("property", property);
    context.setVariable("qrCode", "data:image/png;base64," + qrBase64);
    context.setVariable("mainImageBase64", mainImageBase64);
    context.setVariable("agentName", agentName != null ? agentName : "Support Team");
    context.setVariable("agentEmail", agentEmail != null ? agentEmail : "support@drocainmob.com");
    context.setVariable("agentPhone", agentPhone != null ? agentPhone : "N/A");
    context.setVariable("formattedPrice", formattedPrice);

    String htmlContent = templateEngine.process("property_details_pdf", context);

    try (ByteArrayOutputStream outputStream = new ByteArrayOutputStream()) {

      PdfWriter writer = new PdfWriter(outputStream);
      PdfDocument pdfDoc = new PdfDocument(writer);

      pdfDoc.addEventHandler(PdfDocumentEvent.END_PAGE, new HeaderFooterEventHandler());

      pdfDoc.setDefaultPageSize(PageSize.LETTER);

      ConverterProperties properties = new ConverterProperties();

      FontProvider fontProvider = new DefaultFontProvider();
      properties.setFontProvider(fontProvider);

      HtmlConverter.convertToPdf(htmlContent, pdfDoc, properties);

      pdfDoc.close();
      return outputStream.toByteArray();
    }
  }
}
