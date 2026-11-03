package com.chronicles.media;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.plugins.jpeg.JPEGImageWriteParam;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;
import java.awt.*;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Iterator;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
public class ImageProcessingService {

    public static final long MAX_INPUT_BYTES = 5_242_880; // 5 MB
    public static final long MAX_PIXELS = 25_000_000;
    public static final int MAX_DIMENSION = 2048;

    private final Semaphore semaphore;
    private final Duration acquireTimeout;

    static {
        ImageIO.setUseCache(false);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public ImageProcessingService(@Value("${media.pipeline.max-concurrent-decodes:2}") int maxConcurrentDecodes) {
        this(maxConcurrentDecodes, Duration.ofSeconds(5));
    }

    public ImageProcessingService(int maxConcurrentDecodes, Duration acquireTimeout) {
        this.semaphore = new Semaphore(maxConcurrentDecodes);
        this.acquireTimeout = acquireTimeout;
    }

    public ProcessedImage process(byte[] input) {
        if (input == null || input.length == 0 || input.length > MAX_INPUT_BYTES) {
            throw new ImageRejectedException("A imagem deve ter no máximo 5 MB.");
        }

        // Sniff format - cheapest first
        // 1. GIF
        if (input.length >= 6 && input[0] == 'G' && input[1] == 'I' && input[2] == 'F' && input[3] == '8'
                && (input[4] == '7' || input[4] == '9') && input[5] == 'a') {
            throw new ImageRejectedException("GIF não é aceito. Envie PNG, JPEG ou WebP.");
        }

        // 2. SVG / XML / HTML / text
        int idx = 0;
        if (input.length >= 3 && (input[0] & 0xFF) == 0xEF && (input[1] & 0xFF) == 0xBB && (input[2] & 0xFF) == 0xBF) {
            idx = 3;
        }
        while (idx < input.length && (input[idx] == ' ' || input[idx] == '\t' || input[idx] == '\r' || input[idx] == '\n')) {
            idx++;
        }
        if (idx < input.length && input[idx] == '<') {
            throw new ImageRejectedException("SVG e arquivos de texto não são aceitos. Envie PNG, JPEG ou WebP.");
        }

        // 3. PNG
        boolean isPng = input.length >= 8
                && (input[0] & 0xFF) == 0x89 && input[1] == 'P' && input[2] == 'N' && input[3] == 'G'
                && input[4] == 0x0D && input[5] == 0x0A && input[6] == 0x1A && input[7] == 0x0A;

        // 4. JPEG
        boolean isJpeg = input.length >= 3
                && (input[0] & 0xFF) == 0xFF && (input[1] & 0xFF) == 0xD8 && (input[2] & 0xFF) == 0xFF;

        // 5. WebP
        boolean isWebp = input.length >= 12
                && input[0] == 'R' && input[1] == 'I' && input[2] == 'F' && input[3] == 'F'
                && input[8] == 'W' && input[9] == 'E' && input[10] == 'B' && input[11] == 'P';

        if (!isPng && !isJpeg && !isWebp) {
            throw new ImageRejectedException("Formato não suportado. Envie uma imagem PNG, JPEG ou WebP.");
        }

        // APNG check (scan chunks before IDAT for acTL)
        if (isPng) {
            try {
                scanPngForAnimation(input);
            } catch (ImageRejectedException e) {
                throw e;
            } catch (RuntimeException e) {
                log.warn("Falha ao analisar chunks PNG", e);
                throw new ImageRejectedException("Não foi possível ler a imagem.");
            }
        }

        // WebP animation check
        if (isWebp) {
            try {
                scanWebpForAnimation(input);
            } catch (ImageRejectedException e) {
                throw e;
            } catch (RuntimeException e) {
                log.warn("Falha ao analisar chunks WebP", e);
                throw new ImageRejectedException("Não foi possível ler a imagem.");
            }
        }

        // Acquire semaphore slot for decoding
        boolean acquired;
        try {
            acquired = semaphore.tryAcquire(acquireTimeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Servidor ocupado processando imagens. Tente de novo em instantes.");
        }
        if (!acquired) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Servidor ocupado processando imagens. Tente de novo em instantes.");
        }

        try {
            BufferedImage sourceImage;
            try (ImageInputStream iis = ImageIO.createImageInputStream(new ByteArrayInputStream(input))) {
                if (iis == null) {
                    throw new ImageRejectedException("Não foi possível ler a imagem.");
                }
                Iterator<ImageReader> readers = ImageIO.getImageReaders(iis);
                if (!readers.hasNext()) {
                    throw new ImageRejectedException("Não foi possível ler a imagem.");
                }
                ImageReader reader = readers.next();
                try {
                    reader.setInput(iis, true, false);
                    long width = reader.getWidth(0);
                    long height = reader.getHeight(0);
                    if (width * height > MAX_PIXELS) {
                        throw new ImageRejectedException("A imagem passa de 25 megapixels.");
                    }
                    sourceImage = reader.read(0);
                } finally {
                    reader.dispose();
                }
            } catch (ImageRejectedException e) {
                throw e;
            } catch (IOException | RuntimeException e) {
                log.warn("Falha ao decodificar imagem", e);
                throw new ImageRejectedException("Não foi possível ler a imagem.");
            }

            if (sourceImage == null) {
                throw new ImageRejectedException("Não foi possível ler a imagem.");
            }

            // EXIF Orientation check for JPEG
            if (isJpeg) {
                try {
                    int orientation = readJpegExifOrientation(input);
                    if (orientation > 1) {
                        sourceImage = applyExifOrientation(sourceImage, orientation);
                    }
                } catch (ImageRejectedException e) {
                    throw e;
                } catch (RuntimeException e) {
                    log.warn("Falha ao ler orientação EXIF", e);
                }
            }

            // Downscale if longest dimension > 2048 px
            int origW = sourceImage.getWidth();
            int origH = sourceImage.getHeight();
            int maxDim = Math.max(origW, origH);
            int targetW = origW;
            int targetH = origH;
            if (maxDim > MAX_DIMENSION) {
                double scale = (double) MAX_DIMENSION / maxDim;
                targetW = Math.max(1, (int) Math.round(origW * scale));
                targetH = Math.max(1, (int) Math.round(origH * scale));
            }

            boolean hasAlpha = sourceImage.getColorModel().hasAlpha();
            int targetType = hasAlpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB;
            BufferedImage scaledImage = new BufferedImage(targetW, targetH, targetType);
            Graphics2D g = scaledImage.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.drawImage(sourceImage, 0, 0, targetW, targetH, null);
            g.dispose();

            // Encode: PNG for alpha, JPEG 0.85 for no alpha
            String contentType;
            String extension;
            byte[] encodedBytes;

            if (hasAlpha) {
                contentType = "image/png";
                extension = "png";
                encodedBytes = encodePng(scaledImage);
            } else {
                contentType = "image/jpeg";
                extension = "jpg";
                encodedBytes = encodeJpeg(scaledImage, 0.85f);
            }

            if (encodedBytes.length > MAX_INPUT_BYTES) {
                throw new ImageRejectedException("A imagem processada passou de 5 MB. Envie uma imagem menor.");
            }

            return new ProcessedImage(encodedBytes, contentType, extension, targetW, targetH);
        } finally {
            semaphore.release();
        }
    }

    private void scanPngForAnimation(byte[] input) {
        int offset = 8;
        while (offset + 8 <= input.length) {
            int length = ((input[offset] & 0xFF) << 24)
                    | ((input[offset + 1] & 0xFF) << 16)
                    | ((input[offset + 2] & 0xFF) << 8)
                    | (input[offset + 3] & 0xFF);
            String chunkType = new String(input, offset + 4, 4, StandardCharsets.US_ASCII);
            if ("acTL".equals(chunkType)) {
                throw new ImageRejectedException("PNG animado não é aceito.");
            }
            if ("IDAT".equals(chunkType)) {
                break;
            }
            if (length < 0) {
                break;
            }
            long next = (long) offset + 12 + (length & 0xFFFFFFFFL);
            if (next > input.length || next < 0) {
                break;
            }
            offset = (int) next;
        }
    }

    private void scanWebpForAnimation(byte[] bytes) {
        if (bytes.length < 21) {
            return;
        }
        // VP8X chunk: flags byte at offset 20, animation bit = 0x02
        if (bytes[12] == 'V' && bytes[13] == 'P' && bytes[14] == '8' && bytes[15] == 'X'
                && (bytes[20] & 0x02) != 0) {
            throw new ImageRejectedException("WebP animado não é aceito.");
        }

        // Walk chunks starting at offset 12
        int offset = 12;
        while (offset + 8 <= bytes.length) {
            String fourCC = new String(bytes, offset, 4, StandardCharsets.US_ASCII);
            if ("ANIM".equals(fourCC) || "ANMF".equals(fourCC)) {
                throw new ImageRejectedException("WebP animado não é aceito.");
            }
            long chunkSize = (bytes[offset + 4] & 0xFFL)
                    | ((bytes[offset + 5] & 0xFFL) << 8)
                    | ((bytes[offset + 6] & 0xFFL) << 16)
                    | ((bytes[offset + 7] & 0xFFL) << 24);
            long paddedSize = chunkSize + (chunkSize % 2);
            if (paddedSize < 0 || offset + 8 + paddedSize > Integer.MAX_VALUE) {
                break;
            }
            offset += 8 + (int) paddedSize;
        }
    }

    private int readJpegExifOrientation(byte[] data) {
        int idx = 2; // after SOI
        while (idx + 4 < data.length) {
            if ((data[idx] & 0xFF) != 0xFF) {
                break;
            }
            int marker = data[idx + 1] & 0xFF;
            if (marker == 0xDA || marker == 0xD9) { // SOS or EOI
                break;
            }
            int length = ((data[idx + 2] & 0xFF) << 8) | (data[idx + 3] & 0xFF);
            if (length < 2) {
                break;
            }
            if (marker == 0xE1) { // APP1
                if (idx + 4 + 6 <= data.length) {
                    if (data[idx + 4] == 'E' && data[idx + 5] == 'x' && data[idx + 6] == 'i'
                            && data[idx + 7] == 'f' && data[idx + 8] == 0 && data[idx + 9] == 0) {
                        int tiffOffset = idx + 10;
                        int end = idx + 2 + length;
                        return parseTiffOrientation(data, tiffOffset, end);
                    }
                }
            }
            long nextIdx = (long) idx + 2 + length;
            if (nextIdx > data.length || nextIdx < 0) {
                break;
            }
            idx = (int) nextIdx;
        }
        return 1;
    }

    private int parseTiffOrientation(byte[] data, int tiffOffset, int end) {
        if (tiffOffset + 8 > end || tiffOffset + 8 > data.length) {
            return 1;
        }
        boolean littleEndian;
        if (data[tiffOffset] == 'I' && data[tiffOffset + 1] == 'I') {
            littleEndian = true;
        } else if (data[tiffOffset] == 'M' && data[tiffOffset + 1] == 'M') {
            littleEndian = false;
        } else {
            return 1;
        }

        int fixed = read2(data, tiffOffset + 2, littleEndian);
        if (fixed != 0x002A) {
            return 1;
        }

        int ifd0Offset = read4(data, tiffOffset + 4, littleEndian);
        long dirOffsetLong = (long) tiffOffset + ifd0Offset;
        if (ifd0Offset < 0 || dirOffsetLong < 0 || dirOffsetLong + 2 > end || dirOffsetLong + 2 > data.length) {
            return 1;
        }
        int dirOffset = (int) dirOffsetLong;

        int numEntries = read2(data, dirOffset, littleEndian);
        for (int i = 0; i < numEntries; i++) {
            long entryOffsetLong = (long) dirOffset + 2 + ((long) i * 12);
            if (entryOffsetLong + 12 > end || entryOffsetLong + 12 > data.length || entryOffsetLong < 0) {
                break;
            }
            int entryOffset = (int) entryOffsetLong;
            int tag = read2(data, entryOffset, littleEndian);
            if (tag == 0x0112) {
                return read2(data, entryOffset + 8, littleEndian);
            }
        }
        return 1;
    }

    private static int read2(byte[] data, int offset, boolean littleEndian) {
        if (littleEndian) {
            return (data[offset] & 0xFF) | ((data[offset + 1] & 0xFF) << 8);
        } else {
            return ((data[offset] & 0xFF) << 8) | (data[offset + 1] & 0xFF);
        }
    }

    private static int read4(byte[] data, int offset, boolean littleEndian) {
        if (littleEndian) {
            return (data[offset] & 0xFF) | ((data[offset + 1] & 0xFF) << 8)
                    | ((data[offset + 2] & 0xFF) << 16) | ((data[offset + 3] & 0xFF) << 24);
        } else {
            return ((data[offset] & 0xFF) << 24) | ((data[offset + 1] & 0xFF) << 16)
                    | ((data[offset + 2] & 0xFF) << 8) | (data[offset + 3] & 0xFF);
        }
    }

    BufferedImage applyExifOrientation(BufferedImage source, int orientation) {
        if (orientation <= 1 || orientation > 8) {
            return source;
        }
        int w = source.getWidth();
        int h = source.getHeight();
        int newW = (orientation >= 5) ? h : w;
        int newH = (orientation >= 5) ? w : h;
        int type = source.getType() == 0 ? BufferedImage.TYPE_INT_RGB : source.getType();
        BufferedImage result = new BufferedImage(newW, newH, type);
        Graphics2D g = result.createGraphics();
        AffineTransform at = new AffineTransform();

        switch (orientation) {
            case 2 -> { // Flip horizontal
                at.translate(w, 0);
                at.scale(-1, 1);
            }
            case 3 -> { // Rotate 180
                at.translate(w, h);
                at.rotate(Math.PI);
            }
            case 4 -> { // Flip vertical
                at.translate(0, h);
                at.scale(1, -1);
            }
            case 5 -> { // Transpose: (x,y) -> (y,x)
                at.rotate(Math.PI / 2);
                at.scale(1, -1);
            }
            case 6 -> { // Rotate 90 CW
                at.translate(newW, 0);
                at.rotate(Math.PI / 2);
            }
            case 7 -> { // Transverse: (x,y) -> (newW-y, newH-x)
                at.translate(newW, newH);
                at.rotate(Math.PI / 2);
                at.scale(-1, 1);
            }
            case 8 -> { // Rotate 270 CW (90 CCW)
                at.translate(0, newH);
                at.rotate(-Math.PI / 2);
            }
            default -> {}
        }
        g.setTransform(at);
        g.drawImage(source, 0, 0, null);
        g.dispose();
        return result;
    }

    private byte[] encodePng(BufferedImage image) {
        try {
            Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("png");
            if (!writers.hasNext()) {
                throw new ImageRejectedException("Falha ao recodificar imagem.");
            }
            ImageWriter writer = writers.next();
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            try (ImageOutputStream ios = ImageIO.createImageOutputStream(baos)) {
                writer.setOutput(ios);
                // null metadata to drop any comments or ancillary chunks
                writer.write(null, new IIOImage(image, null, null), null);
            } finally {
                writer.dispose();
            }
            return baos.toByteArray();
        } catch (IOException e) {
            throw new ImageRejectedException("Falha ao recodificar imagem.");
        }
    }

    private byte[] encodeJpeg(BufferedImage image, float quality) {
        try {
            Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpeg");
            if (!writers.hasNext()) {
                throw new ImageRejectedException("Falha ao recodificar imagem.");
            }
            ImageWriter writer = writers.next();
            JPEGImageWriteParam param = new JPEGImageWriteParam(null);
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(quality);

            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            try (ImageOutputStream ios = ImageIO.createImageOutputStream(baos)) {
                writer.setOutput(ios);
                // null metadata to drop EXIF, APP markers, etc.
                writer.write(null, new IIOImage(image, null, null), param);
            } finally {
                writer.dispose();
            }
            return baos.toByteArray();
        } catch (IOException e) {
            throw new ImageRejectedException("Falha ao recodificar imagem.");
        }
    }
}
