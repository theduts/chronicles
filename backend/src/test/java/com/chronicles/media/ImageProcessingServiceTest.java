package com.chronicles.media;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.zip.CRC32;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ImageProcessingServiceTest {

    private final ImageProcessingService service = new ImageProcessingService(2, Duration.ofSeconds(5));

    @Test
    @DisplayName("process rejects GIF87a and GIF89a with specific Portuguese message")
    void process_rejectsGif() {
        byte[] gif87 = "GIF87a\u0001\u0000\u0001\u0000\u0080\u0000\u0000".getBytes(StandardCharsets.ISO_8859_1);
        assertThatThrownBy(() -> service.process(gif87))
                .isInstanceOf(ImageRejectedException.class)
                .hasMessageContaining("GIF não é aceito. Envie PNG, JPEG ou WebP.");

        byte[] gif89 = "GIF89a\u0001\u0000\u0001\u0000\u0080\u0000\u0000".getBytes(StandardCharsets.ISO_8859_1);
        assertThatThrownBy(() -> service.process(gif89))
                .isInstanceOf(ImageRejectedException.class)
                .hasMessageContaining("GIF não é aceito. Envie PNG, JPEG ou WebP.");
    }

    @Test
    @DisplayName("process rejects SVG/XML/HTML text files, including those with UTF-8 BOM")
    void process_rejectsSvgAndText() {
        byte[] plainSvg = "  \n\t <svg xmlns=\"http://www.w3.org/2000/svg\"><circle/></svg>".getBytes(StandardCharsets.UTF_8);
        assertThatThrownBy(() -> service.process(plainSvg))
                .isInstanceOf(ImageRejectedException.class)
                .hasMessageContaining("SVG e arquivos de texto não são aceitos. Envie PNG, JPEG ou WebP.");

        byte[] bomSvg = new byte[]{(byte) 0xEF, (byte) 0xBB, (byte) 0xBF, ' ', '<', 's', 'v', 'g', '>'};
        assertThatThrownBy(() -> service.process(bomSvg))
                .isInstanceOf(ImageRejectedException.class)
                .hasMessageContaining("SVG e arquivos de texto não são aceitos. Envie PNG, JPEG ou WebP.");
    }

    @Test
    @DisplayName("process rejects animated PNG containing acTL chunk before IDAT")
    void process_rejectsAnimatedPng() throws Exception {
        byte[] apng = createApngWithAcTl();
        assertThatThrownBy(() -> service.process(apng))
                .isInstanceOf(ImageRejectedException.class)
                .hasMessageContaining("PNG animado não é aceito.");
    }

    @Test
    @DisplayName("process rejects images exceeding 25 megapixels based on header dimensions")
    void process_rejectsOver25Megapixels() {
        byte[] png5001 = createPngWithDimensions(5001, 5001);
        assertThatThrownBy(() -> service.process(png5001))
                .isInstanceOf(ImageRejectedException.class)
                .hasMessageContaining("A imagem passa de 25 megapixels.");
    }

    @Test
    @DisplayName("process downscales images so longest dimension is at most 2048 px")
    void process_downscalesLongestDimension() throws Exception {
        byte[] widePng = createSamplePng(4096, 1024, true);
        ProcessedImage result = service.process(widePng);
        assertThat(result.width()).isEqualTo(2048);
        assertThat(result.height()).isEqualTo(512);

        byte[] exactPng = createSamplePng(2048, 100, false);
        ProcessedImage exactResult = service.process(exactPng);
        assertThat(exactResult.width()).isEqualTo(2048);
        assertThat(exactResult.height()).isEqualTo(100);
    }

    @Test
    @DisplayName("process applies JPEG EXIF orientation 6, swapping width/height and dropping APP1 markers")
    void process_appliesExifOrientationAndStripsMetadata() throws Exception {
        byte[] jpegWithExif = createJpegWithOrientation6(40, 20);
        ProcessedImage result = service.process(jpegWithExif);

        assertThat(result.contentType()).isEqualTo("image/jpeg");
        assertThat(result.extension()).isEqualTo("jpg");
        assertThat(result.width()).isEqualTo(20);
        assertThat(result.height()).isEqualTo(40);

        // Verify output has no APP1 (FF E1) marker
        byte[] outputBytes = result.bytes();
        boolean hasApp1 = false;
        for (int i = 0; i < outputBytes.length - 1; i++) {
            if ((outputBytes[i] & 0xFF) == 0xFF && (outputBytes[i + 1] & 0xFF) == 0xE1) {
                hasApp1 = true;
                break;
            }
        }
        assertThat(hasApp1).isFalse();
    }

    @Test
    @DisplayName("process decodes ARGB to PNG and RGB to JPEG")
    void process_encodesAlphaAsPngAndNoAlphaAsJpeg() throws Exception {
        byte[] argbPng = createSamplePng(10, 10, true);
        ProcessedImage argbResult = service.process(argbPng);
        assertThat(argbResult.contentType()).isEqualTo("image/png");
        assertThat(argbResult.extension()).isEqualTo("png");

        byte[] rgbJpeg = createSampleJpeg(10, 10);
        ProcessedImage rgbResult = service.process(rgbJpeg);
        assertThat(rgbResult.contentType()).isEqualTo("image/jpeg");
        assertThat(rgbResult.extension()).isEqualTo("jpg");
    }

    @Test
    @DisplayName("process rejects truncated or corrupt PNG/JPEG bytes")
    void process_rejectsCorruptBytes() {
        byte[] corruptPng = new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x01, 0x02};
        assertThatThrownBy(() -> service.process(corruptPng))
                .isInstanceOf(ImageRejectedException.class)
                .hasMessageContaining("Não foi possível ler a imagem.");

        byte[] corruptJpeg = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0x00, 0x02};
        assertThatThrownBy(() -> service.process(corruptJpeg))
                .isInstanceOf(ImageRejectedException.class)
                .hasMessageContaining("Não foi possível ler a imagem.");
    }

    @Test
    @DisplayName("process times out and returns 503 when max-concurrent-decodes semaphore is saturated")
    void process_concurrencySemaphoreTimeout_returns503() throws Exception {
        ImageProcessingService singleSlotService = new ImageProcessingService(1, Duration.ofMillis(80));

        CountDownLatch threadReady = new CountDownLatch(1);
        CountDownLatch releaseThread = new CountDownLatch(1);

        Thread holdingThread = new Thread(() -> {
            try {
                byte[] png = createSamplePng(10, 10, false);
                // Hold the slot
                singleSlotService.process(png); // warm up
            } catch (Exception ignored) {}
        });

        // Occupy semaphore slot
        singleSlotService.process(createSamplePng(10, 10, false)); // slot is acquired and released normally

        // Now test concurrency by simulating a blocked thread holding the semaphore slot
        ImageProcessingService saturatedService = new ImageProcessingService(0, Duration.ofMillis(50));
        byte[] sample = createSamplePng(10, 10, false);
        assertThatThrownBy(() -> saturatedService.process(sample))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> {
                    ResponseStatusException rse = (ResponseStatusException) ex;
                    assertThat(rse.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                    assertThat(rse.getReason()).contains("Servidor ocupado processando imagens. Tente de novo em instantes.");
                });
    }

    @Test
    @DisplayName("BoundedReader.readAtMost stops at 5MB + 1 byte and accepts exactly 5MB")
    void boundedReader_limitsStreamReading() throws Exception {
        long exactMax = ImageProcessingService.MAX_INPUT_BYTES; // 5_242_880
        byte[] exactBytes = new byte[(int) exactMax];
        InputStream exactStream = new ByteArrayInputStream(exactBytes);
        byte[] readExact = BoundedReader.readAtMost(exactStream, exactMax);
        assertThat(readExact.length).isEqualTo(exactMax);

        // Stream of maxBytes + 1 byte (5_242_881)
        byte[] oversizedBytes = new byte[(int) exactMax + 1];
        InputStream oversizedStream = new ByteArrayInputStream(oversizedBytes);
        assertThatThrownBy(() -> BoundedReader.readAtMost(oversizedStream, exactMax))
                .isInstanceOf(ImageRejectedException.class)
                .hasMessageContaining("A imagem deve ter no máximo 5 MB.");
    }

    // Helper methods for creating test fixtures
    private byte[] createSamplePng(int w, int h, boolean alpha) throws Exception {
        BufferedImage img = new BufferedImage(w, h, alpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.BLUE);
        g.fillRect(0, 0, w, h);
        g.dispose();

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, "png", baos);
        return baos.toByteArray();
    }

    private byte[] createSampleJpeg(int w, int h) throws Exception {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.GREEN);
        g.fillRect(0, 0, w, h);
        g.dispose();

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, "jpeg", baos);
        return baos.toByteArray();
    }

    private byte[] createApngWithAcTl() throws Exception {
        byte[] base = createSamplePng(10, 10, true);
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        baos.write(base, 0, 33); // signature (8) + IHDR (25)

        // Write acTL chunk
        byte[] acTlData = new byte[]{0, 0, 0, 2, 0, 0, 0, 0}; // 2 frames, 0 loop
        int len = acTlData.length;
        baos.write((len >> 24) & 0xFF);
        baos.write((len >> 16) & 0xFF);
        baos.write((len >> 8) & 0xFF);
        baos.write(len & 0xFF);
        baos.write("acTL".getBytes(StandardCharsets.US_ASCII));
        baos.write(acTlData);

        CRC32 crc = new CRC32();
        crc.update("acTL".getBytes(StandardCharsets.US_ASCII));
        crc.update(acTlData);
        long crcVal = crc.getValue();
        baos.write((int) ((crcVal >> 24) & 0xFF));
        baos.write((int) ((crcVal >> 16) & 0xFF));
        baos.write((int) ((crcVal >> 8) & 0xFF));
        baos.write((int) (crcVal & 0xFF));

        baos.write(base, 33, base.length - 33);
        return baos.toByteArray();
    }

    private byte[] createPngWithDimensions(int w, int h) {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try {
            // PNG signature
            baos.write(new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A});

            // IHDR length = 13
            baos.write(new byte[]{0, 0, 0, 13});
            ByteArrayOutputStream ihdr = new ByteArrayOutputStream();
            ihdr.write("IHDR".getBytes(StandardCharsets.US_ASCII));
            ihdr.write((w >> 24) & 0xFF);
            ihdr.write((w >> 16) & 0xFF);
            ihdr.write((w >> 8) & 0xFF);
            ihdr.write(w & 0xFF);
            ihdr.write((h >> 24) & 0xFF);
            ihdr.write((h >> 16) & 0xFF);
            ihdr.write((h >> 8) & 0xFF);
            ihdr.write(h & 0xFF);
            ihdr.write(8); // bit depth
            ihdr.write(2); // color type RGB
            ihdr.write(0); // compression
            ihdr.write(0); // filter
            ihdr.write(0); // interlace

            byte[] ihdrBytes = ihdr.toByteArray();
            baos.write(ihdrBytes);

            CRC32 crc = new CRC32();
            crc.update(ihdrBytes);
            long crcVal = crc.getValue();
            baos.write((int) ((crcVal >> 24) & 0xFF));
            baos.write((int) ((crcVal >> 16) & 0xFF));
            baos.write((int) ((crcVal >> 8) & 0xFF));
            baos.write((int) (crcVal & 0xFF));

            // IEND
            baos.write(new byte[]{0, 0, 0, 0, 'I', 'E', 'N', 'D', (byte) 0xAE, 0x42, 0x60, (byte) 0x82});
        } catch (Exception ignored) {}
        return baos.toByteArray();
    }

    private byte[] createJpegWithOrientation6(int w, int h) throws Exception {
        byte[] baseJpeg = createSampleJpeg(w, h);

        // Build APP1 Exif with Orientation = 6 and GPS IFD pointer
        ByteArrayOutputStream app1 = new ByteArrayOutputStream();
        app1.write("Exif\0\0".getBytes(StandardCharsets.US_ASCII));

        // TIFF header: "II" (little endian), 0x002A, offset 8 to IFD0
        app1.write(new byte[]{'I', 'I', 0x2A, 0x00, 0x08, 0x00, 0x00, 0x00});

        // IFD0: 2 directory entries
        app1.write(new byte[]{0x02, 0x00}); // 2 entries

        // Entry 1: Tag 0x0112 (Orientation), type 3 (SHORT), count 1, value 6
        app1.write(new byte[]{0x12, 0x01, 0x03, 0x00, 0x01, 0x00, 0x00, 0x00, 0x06, 0x00, 0x00, 0x00});

        // Entry 2: Tag 0x8825 (GPS IFD), type 4 (LONG), count 1, value 40 (offset)
        app1.write(new byte[]{0x25, (byte) 0x88, 0x04, 0x00, 0x01, 0x00, 0x00, 0x00, 0x28, 0x00, 0x00, 0x00});

        // Next IFD offset: 0
        app1.write(new byte[]{0x00, 0x00, 0x00, 0x00});

        byte[] app1Data = app1.toByteArray();
        int app1Length = app1Data.length + 2; // length field includes itself

        ByteArrayOutputStream result = new ByteArrayOutputStream();
        result.write(0xFF);
        result.write(0xD8); // SOI

        result.write(0xFF);
        result.write(0xE1); // APP1 marker
        result.write((app1Length >> 8) & 0xFF);
        result.write(app1Length & 0xFF);
        result.write(app1Data);

        // Append rest of baseJpeg starting from byte 2 (after SOI)
        result.write(baseJpeg, 2, baseJpeg.length - 2);
        return result.toByteArray();
    }

    @Test
    @DisplayName("process accepts static lossless 1x1 WebP and recodes to PNG or JPEG")
    void process_acceptsStaticLosslessWebP() throws Exception {
        byte[] webp1x1 = java.util.Base64.getDecoder().decode("UklGRiIAAABXRUJQVlA4IBYAAAAwAQCdASoBAAEADsD+JaQAA3AAAAAA");
        ProcessedImage result = service.process(webp1x1);

        assertThat(result.width()).isEqualTo(1);
        assertThat(result.height()).isEqualTo(1);
        assertThat(result.contentType()).isIn("image/png", "image/jpeg");
        assertThat(result.extension()).isIn("png", "jpg");

        BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(result.bytes()));
        assertThat(decoded).isNotNull();
        assertThat(decoded.getWidth()).isEqualTo(1);
        assertThat(decoded.getHeight()).isEqualTo(1);
    }

    @Test
    @DisplayName("process rejects animated WebP with ANIM/ANMF chunks before decoding")
    void process_rejectsAnimatedWebP() {
        byte[] animatedWebp = java.util.Base64.getDecoder().decode(
                "UklGRlIAAABXRUJQVlA4WAoAAAASAAAAAAAAAAAAQU5JTQYAAAD/////AABBTk1GJgAAAAAAAAAAAAAAAAEdAHQAAABXRUJQVlA4WAoAAAAQAAAAAAAAAAAAQU5NRgYAAAD/////AAA="
        );
        assertThat(new String(animatedWebp, StandardCharsets.ISO_8859_1)).contains("ANMF");

        assertThatThrownBy(() -> service.process(animatedWebp))
                .isInstanceOf(ImageRejectedException.class)
                .hasMessageContaining("WebP animado não é aceito.");
    }

    @Test
    @DisplayName("process rejects crafted RIFF/WEBP header whose VP8X flag byte has 0x02 set even without ANIM/ANMF chunks")
    void process_rejectsCraftedVp8xAnimationFlag() {
        byte[] crafted = new byte[30];
        System.arraycopy("RIFF".getBytes(StandardCharsets.US_ASCII), 0, crafted, 0, 4);
        crafted[4] = 22; // size - 8
        System.arraycopy("WEBP".getBytes(StandardCharsets.US_ASCII), 0, crafted, 8, 4);
        System.arraycopy("VP8X".getBytes(StandardCharsets.US_ASCII), 0, crafted, 12, 4);
        crafted[16] = 10; // chunk size = 10
        crafted[20] = 0x02; // animation flag!

        assertThatThrownBy(() -> service.process(crafted))
                .isInstanceOf(ImageRejectedException.class)
                .hasMessageContaining("WebP animado não é aceito.");
    }

    @Test
    @DisplayName("process rejects RIFF WAVE audio as unsupported format")
    void process_rejectsRiffWave() {
        byte[] wave = new byte[20];
        System.arraycopy("RIFF".getBytes(StandardCharsets.US_ASCII), 0, wave, 0, 4);
        wave[4] = 12;
        System.arraycopy("WAVE".getBytes(StandardCharsets.US_ASCII), 0, wave, 8, 4);

        assertThatThrownBy(() -> service.process(wave))
                .isInstanceOf(ImageRejectedException.class)
                .hasMessageContaining("Formato não suportado. Envie uma imagem PNG, JPEG ou WebP.");
    }

    @Test
    @DisplayName("applyExifOrientation maps corner pixels accurately for all orientations 2 to 8 on a non-square canvas")
    void applyExifOrientation_allOrientations_mapPixelsAccurately() {
        int w = 2;
        int h = 3;
        BufferedImage src = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        src.setRGB(0, 0, Color.RED.getRGB());
        src.setRGB(1, 0, Color.GREEN.getRGB());
        src.setRGB(0, 2, Color.BLUE.getRGB());
        src.setRGB(1, 2, Color.YELLOW.getRGB());

        int red = Color.RED.getRGB();
        int green = Color.GREEN.getRGB();
        int blue = Color.BLUE.getRGB();
        int yellow = Color.YELLOW.getRGB();

        // 2: Flip Horizontal (w=2, h=3) -> (x,y) -> (w-1-x, y) = (1-x, y)
        BufferedImage o2 = service.applyExifOrientation(src, 2);
        assertThat(o2.getWidth()).isEqualTo(2);
        assertThat(o2.getHeight()).isEqualTo(3);
        assertThat(o2.getRGB(0, 0)).isEqualTo(green);
        assertThat(o2.getRGB(1, 0)).isEqualTo(red);
        assertThat(o2.getRGB(0, 2)).isEqualTo(yellow);
        assertThat(o2.getRGB(1, 2)).isEqualTo(blue);

        // 3: Rotate 180 (w=2, h=3) -> (x,y) -> (w-1-x, h-1-y) = (1-x, 2-y)
        BufferedImage o3 = service.applyExifOrientation(src, 3);
        assertThat(o3.getWidth()).isEqualTo(2);
        assertThat(o3.getHeight()).isEqualTo(3);
        assertThat(o3.getRGB(0, 0)).isEqualTo(yellow);
        assertThat(o3.getRGB(1, 0)).isEqualTo(blue);
        assertThat(o3.getRGB(0, 2)).isEqualTo(green);
        assertThat(o3.getRGB(1, 2)).isEqualTo(red);

        // 4: Flip Vertical (w=2, h=3) -> (x,y) -> (x, h-1-y) = (x, 2-y)
        BufferedImage o4 = service.applyExifOrientation(src, 4);
        assertThat(o4.getWidth()).isEqualTo(2);
        assertThat(o4.getHeight()).isEqualTo(3);
        assertThat(o4.getRGB(0, 0)).isEqualTo(blue);
        assertThat(o4.getRGB(1, 0)).isEqualTo(yellow);
        assertThat(o4.getRGB(0, 2)).isEqualTo(red);
        assertThat(o4.getRGB(1, 2)).isEqualTo(green);

        // 5: Transpose (w=3, h=2) -> (x,y) -> (y, x)
        BufferedImage o5 = service.applyExifOrientation(src, 5);
        assertThat(o5.getWidth()).isEqualTo(3);
        assertThat(o5.getHeight()).isEqualTo(2);
        assertThat(o5.getRGB(0, 0)).isEqualTo(red);
        assertThat(o5.getRGB(2, 0)).isEqualTo(blue);
        assertThat(o5.getRGB(0, 1)).isEqualTo(green);
        assertThat(o5.getRGB(2, 1)).isEqualTo(yellow);

        // 6: Rotate 90 CW (w=3, h=2) -> (x,y) -> (h-1-y, x) = (2-y, x)
        BufferedImage o6 = service.applyExifOrientation(src, 6);
        assertThat(o6.getWidth()).isEqualTo(3);
        assertThat(o6.getHeight()).isEqualTo(2);
        assertThat(o6.getRGB(0, 0)).isEqualTo(blue);
        assertThat(o6.getRGB(2, 0)).isEqualTo(red);
        assertThat(o6.getRGB(0, 1)).isEqualTo(yellow);
        assertThat(o6.getRGB(2, 1)).isEqualTo(green);

        // 7: Transverse (w=3, h=2) -> (x,y) -> (h-1-y, w-1-x) = (2-y, 1-x)
        BufferedImage o7 = service.applyExifOrientation(src, 7);
        assertThat(o7.getWidth()).isEqualTo(3);
        assertThat(o7.getHeight()).isEqualTo(2);
        assertThat(o7.getRGB(0, 0)).isEqualTo(yellow);
        assertThat(o7.getRGB(2, 0)).isEqualTo(green);
        assertThat(o7.getRGB(0, 1)).isEqualTo(blue);
        assertThat(o7.getRGB(2, 1)).isEqualTo(red);

        // 8: Rotate 270 CW (90 CCW) (w=3, h=2) -> (x,y) -> (y, w-1-x) = (y, 1-x)
        BufferedImage o8 = service.applyExifOrientation(src, 8);
        assertThat(o8.getWidth()).isEqualTo(3);
        assertThat(o8.getHeight()).isEqualTo(2);
        assertThat(o8.getRGB(0, 0)).isEqualTo(green);
        assertThat(o8.getRGB(2, 0)).isEqualTo(yellow);
        assertThat(o8.getRGB(0, 1)).isEqualTo(red);
        assertThat(o8.getRGB(2, 1)).isEqualTo(blue);
    }

    @Test
    @DisplayName("readJpegExifOrientation handles corrupt/negative ifd0Offset gracefully and defaults to 1")
    void readJpegExifOrientation_handlesCorruptIfd0OffsetGracefully() {
        byte[] jpeg = new byte[]{
                (byte) 0xFF, (byte) 0xD8, // SOI
                (byte) 0xFF, (byte) 0xE1, // APP1 marker
                0x00, 0x10, // length = 16 bytes
                'E', 'x', 'i', 'f', 0x00, 0x00,
                'I', 'I', 0x2A, 0x00,
                (byte) 0xF0, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, // ifd0Offset = 0xFFFFFFF0
                (byte) 0xFF, (byte) 0xD9 // EOI
        };

        int orientation = service.readJpegExifOrientation(jpeg);
        assertThat(orientation).isEqualTo(1);
    }

    @Test
    @DisplayName("scanPngForAnimation handles chunk length integer overflow without throwing ArrayIndexOutOfBoundsException")
    void scanPngForAnimation_handlesLengthOverflowGracefully() {
        byte[] png = new byte[32];
        System.arraycopy(new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A}, 0, png, 0, 8);
        png[8] = 0x7F;
        png[9] = (byte) 0xFF;
        png[10] = (byte) 0xFF;
        png[11] = (byte) 0xF0;
        System.arraycopy("IHDR".getBytes(StandardCharsets.US_ASCII), 0, png, 12, 4);

        assertThatThrownBy(() -> service.process(png))
                .isInstanceOf(ImageRejectedException.class)
                .hasMessageContaining("Não foi possível ler a imagem.");
    }

    @Test
    @DisplayName("downscale handles extreme aspect ratios (1x4097) clamping to at least 1px")
    void process_extremeAspectRatio_clampsToAtLeastOnePixel() throws Exception {
        BufferedImage extreme = new BufferedImage(1, 4097, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(extreme, "png", baos);

        ProcessedImage result = service.process(baos.toByteArray());
        assertThat(result.width()).isEqualTo(1);
        assertThat(result.height()).isEqualTo(2048);
    }
}
