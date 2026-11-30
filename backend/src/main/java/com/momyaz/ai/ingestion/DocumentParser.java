package com.momyaz.ai.ingestion;

import com.momyaz.common.storage.FileValidationHelper;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xslf.usermodel.XSLFShape;
import org.apache.poi.xslf.usermodel.XSLFSlide;
import org.apache.poi.xslf.usermodel.XSLFTextShape;
import org.springframework.stereotype.Component;

@Component
public class DocumentParser {

    private static final int MAX_CHUNK_CHARS = 900;
    private static final int OVERLAP_CHARS = 120;

    public List<ParsedChunk> parseAndChunk(String filename, byte[] bytes) throws IOException {
        String ext = FileValidationHelper.extractExtension(filename);
        List<PageSegment> segments = switch (ext) {
            case "pdf" -> parsePdf(bytes);
            case "pptx" -> parsePptx(bytes);
            case "txt", "md" -> List.of(new PageSegment(1, "Page 1", new String(bytes, StandardCharsets.UTF_8)));
            default -> List.of();
        };

        List<ParsedChunk> chunks = new ArrayList<>();
        int chunkIndex = 0;
        for (PageSegment seg : segments) {
            String normalized = seg.text() == null ? "" : seg.text().replaceAll("\\s+", " ").trim();
            if (normalized.isEmpty()) {
                continue;
            }
            for (String piece : splitWithOverlap(normalized)) {
                chunks.add(new ParsedChunk(chunkIndex++, seg.number(), seg.label(), piece));
            }
        }
        return chunks;
    }

    private List<PageSegment> parsePdf(byte[] bytes) throws IOException {
        List<PageSegment> pages = new ArrayList<>();
        try (PDDocument doc = Loader.loadPDF(bytes)) {
            PDFTextStripper stripper = new PDFTextStripper();
            int total = doc.getNumberOfPages();
            for (int p = 1; p <= total; p++) {
                stripper.setStartPage(p);
                stripper.setEndPage(p);
                String text = stripper.getText(doc);
                pages.add(new PageSegment(p, "Page " + p, text));
            }
        }
        return pages;
    }

    private List<PageSegment> parsePptx(byte[] bytes) throws IOException {
        List<PageSegment> slides = new ArrayList<>();
        try (XMLSlideShow ppt = new XMLSlideShow(new ByteArrayInputStream(bytes))) {
            List<XSLFSlide> slideList = ppt.getSlides();
            for (int i = 0; i < slideList.size(); i++) {
                int slideNum = i + 1;
                StringBuilder sb = new StringBuilder();
                for (XSLFShape shape : slideList.get(i).getShapes()) {
                    if (shape instanceof XSLFTextShape textShape && textShape.getText() != null) {
                        sb.append(textShape.getText()).append('\n');
                    }
                }
                slides.add(new PageSegment(slideNum, "Slide " + slideNum, sb.toString()));
            }
        }
        return slides;
    }

    private List<String> splitWithOverlap(String text) {
        if (text.length() <= MAX_CHUNK_CHARS) {
            return List.of(text);
        }
        List<String> parts = new ArrayList<>();
        int start = 0;
        while (start < text.length()) {
            int end = Math.min(text.length(), start + MAX_CHUNK_CHARS);
            parts.add(text.substring(start, end).trim());
            if (end >= text.length()) {
                break;
            }
            start = Math.max(start + 1, end - OVERLAP_CHARS);
        }
        return parts;
    }

    private record PageSegment(int number, String label, String text) {}

    public record ParsedChunk(int chunkIndex, int pageOrSlideNumber, String locationLabel, String content) {}
}
