package com.back.chat.application;

import com.back.chat.EmbeddingProperties;
import jakarta.annotation.PreDestroy;
import java.io.InputStream;
import java.io.StringWriter;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;
import lombok.extern.slf4j.Slf4j;
import org.apache.tika.extractor.EmbeddedDocumentExtractor;
import org.apache.tika.io.TikaInputStream;
import org.apache.tika.metadata.Metadata;
import org.apache.tika.parser.ParseContext;
import org.apache.tika.parser.Parser;
import org.apache.tika.parser.microsoft.OfficeParser;
import org.apache.tika.parser.microsoft.ooxml.OOXMLParser;
import org.apache.tika.parser.pdf.PDFParser;
import org.apache.tika.parser.txt.TXTParser;
import org.apache.tika.sax.BodyContentHandler;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.xml.sax.ContentHandler;

/**
 * 파일에서 글자를 뽑는다 (정책 6.1 제2항: PDF, 워드·엑셀·파워포인트 문서, 텍스트, 마크다운, CSV).
 * <p>
 * 파서 자원 보호: 형식은 확장자로 정하고 그 형식의 파서 하나만 쓴다(내용을 보고 아무 파서나 고르지 않는다).
 * 문서 안에 들어 있는 다른 문서(첨부, 압축)는 열지 않는다. 한 파일의 추출은 {@code extract-timeout} 안에 끝나야 한다.
 * 압축 해제 비율·항목 크기 같은 라이브러리 기본 보호는 끄지 않는다. 글자 수 상한은 두지 않는다 (정책 6.2 제4항).
 */
@Slf4j
@Component
public class FileTextExtractor {

    /** 추출 결과의 종류. 실패 종류는 반영 상태 {@code errorCode}가 된다 */
    public enum Outcome {
        TEXT, UNSUPPORTED, EMPTY_TEXT, TEXT_EXTRACTION_FAILED
    }

    public record Extraction(Outcome outcome, @Nullable String text) {

        static Extraction of(Outcome outcome) {
            return new Extraction(outcome, null);
        }
    }

    private static final Map<String, Supplier<Parser>> PARSERS = Map.of(
            "pdf", PDFParser::new,
            "docx", OOXMLParser::new,
            "xlsx", OOXMLParser::new,
            "pptx", OOXMLParser::new,
            "doc", OfficeParser::new,
            "xls", OfficeParser::new,
            "ppt", OfficeParser::new,
            "txt", TXTParser::new,
            "md", TXTParser::new,
            "csv", TXTParser::new);

    /** 텍스트로 읽는 확장자. 실제 형식이 텍스트가 아니면(이름만 바꾼 바이너리) 읽지 않는다 */
    private static final java.util.Set<String> TEXT = java.util.Set.of("txt", "md", "csv");

    private final EmbeddingProperties properties;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    public FileTextExtractor(EmbeddingProperties properties) {
        this.properties = properties;
    }

    /** 읽을 수 있는 형식인지 이름과 저장된 실제 형식으로 판단한다 */
    public boolean supports(String name, @Nullable String detectedType) {
        String extension = extension(name);
        if (!PARSERS.containsKey(extension)) {
            return false;
        }
        return !TEXT.contains(extension) || detectedType == null || detectedType.startsWith("text/");
    }

    /** 스트림 전체를 읽어 글자를 뽑는다. 스트림은 호출한 쪽이 닫는다 */
    public Extraction extract(String name, @Nullable String detectedType, InputStream content) {
        if (!supports(name, detectedType)) {
            return Extraction.of(Outcome.UNSUPPORTED);
        }
        Parser parser = PARSERS.get(extension(name)).get();
        Future<String> future = executor.submit(() -> parse(parser, content));
        try {
            String text = future.get(properties.extractTimeout().toMillis(), TimeUnit.MILLISECONDS);
            return text.isBlank() ? Extraction.of(Outcome.EMPTY_TEXT) : new Extraction(Outcome.TEXT, text);
        } catch (TimeoutException e) {
            future.cancel(true);
            log.warn("Text extraction timed out: extension={}", extension(name));
            return Extraction.of(Outcome.TEXT_EXTRACTION_FAILED);
        } catch (ExecutionException e) {
            log.warn("Text extraction failed: extension={}, error={}", extension(name),
                    e.getCause() == null ? null : e.getCause().getClass().getName());
            return Extraction.of(Outcome.TEXT_EXTRACTION_FAILED);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            future.cancel(true);
            return Extraction.of(Outcome.TEXT_EXTRACTION_FAILED);
        }
    }

    private static String parse(Parser parser, InputStream content) throws Exception {
        StringWriter writer = new StringWriter();
        ContentHandler handler = new BodyContentHandler(writer);
        ParseContext context = new ParseContext();
        context.set(EmbeddedDocumentExtractor.class, SkipEmbedded.INSTANCE);
        try (TikaInputStream stream = TikaInputStream.get(content)) {
            parser.parse(stream, handler, new Metadata(), context);
        }
        return writer.toString();
    }

    @PreDestroy
    void shutdown() {
        executor.shutdownNow();
    }

    static String extension(String name) {
        int dot = name.lastIndexOf('.');
        return dot <= 0 || dot == name.length() - 1 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    /** 문서 안의 문서는 열지 않는다 */
    private enum SkipEmbedded implements EmbeddedDocumentExtractor {
        INSTANCE;

        @Override
        public boolean shouldParseEmbedded(Metadata metadata, ParseContext parseContext) {
            return false;
        }

        @Override
        public void parseEmbedded(TikaInputStream stream, ContentHandler handler, Metadata metadata,
                ParseContext parseContext, boolean outputHtml) {
            // 열지 않는다
        }
    }
}
