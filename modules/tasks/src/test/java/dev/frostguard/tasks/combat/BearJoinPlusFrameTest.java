package dev.frostguard.tasks.combat;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.vision.match.OpenCvPatternLocator;
import dev.frostguard.vision.ocr.OcrEngine;
import dev.frostguard.vision.ocr.OcrException;
import dev.frostguard.engine.nav.CommonOCRSettings;

class BearJoinPlusFrameTest {

    private static final PointData ORIGIN = new PointData(0, 0);
    private static final PointData FULL = new PointData(720, 1280);

    @BeforeAll
    static void loadNative() throws Exception {
        OpenCvPatternLocator.loadNativeLibrary();
    }

    @Test
    void greenPlusIsJoinable() throws Exception {
        RawImageData frame = load("bearhunt/war-green-plus.png");
        ImageSearchResultData match = firstPlus(frame);
        assertTrue(match.isFound(), "green + should match, score=" + match.getMatchScore());
        assertTrue(BearJoinPlusGate.isJoinableGreen(frame, match));
    }

    @Test
    void greyPlusStillMatchesTemplateButIsNotJoinable() throws Exception {
        RawImageData frame = load("bearhunt/war-grey-plus.png");
        ImageSearchResultData match = firstPlus(frame);
        assertTrue(match.isFound(),
                "live grey + still matches the green template, score=" + match.getMatchScore());
        assertTrue(match.getMatchScore() >= 90.0);
        assertFalse(BearJoinPlusGate.isJoinableGreen(frame, match));
    }

    @Test
    void alreadyJoinedBluePlusIsNotAJoinTarget() throws Exception {
        RawImageData frame = load("bearhunt/war-blue-plus.png");
        ImageSearchResultData match = firstPlus(frame);
        assertFalse(match.isFound() && BearJoinPlusGate.isJoinableGreen(frame, match));
    }

    @Test
    void readsTroopFillFromGreenRallyCard() throws Exception, OcrException {
        RawImageData frame = load("bearhunt/war-green-plus.png");
        ImageSearchResultData match = firstPlus(frame);
        var area = BearRallyTroopFill.troopsArea(match);
        String text = OcrEngine.recognizeText(
                frame, area.topLeft(), area.bottomRight(),
                CommonOCRSettings.BEAR_RALLY_TROOP_FILL_SETTINGS);
        var fill = BearRallyTroopFill.parse(text);
        assertTrue(fill.isPresent(), "troop OCR='" + text + "'");
        assertTrue(fill.get().current() == 181190, "troop OCR='" + text + "'");
        assertTrue(fill.get().max() == 1348790, "troop OCR='" + text + "'");
        assertTrue(fill.get().hasRoomForJoin());
    }

    private static ImageSearchResultData firstPlus(RawImageData frame) {
        List<ImageSearchResultData> hits = OpenCvPatternLocator.locateAllPatterns(
                frame,
                TemplatesEnum.BEAR_JOIN_PLUS_ICON.getTemplate(),
                ORIGIN,
                FULL,
                90,
                8);
        if (hits == null || hits.isEmpty()) {
            return ImageSearchResultData.miss();
        }
        return hits.get(0);
    }

    private static RawImageData load(String resource) throws IOException {
        try (InputStream in = BearJoinPlusFrameTest.class.getClassLoader().getResourceAsStream(resource)) {
            BufferedImage image = ImageIO.read(Objects.requireNonNull(in, resource));
            int width = image.getWidth();
            int height = image.getHeight();
            byte[] pixels = new byte[width * height * 4];
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    int rgb = image.getRGB(x, y);
                    int index = (y * width + x) * 4;
                    pixels[index] = (byte) ((rgb >> 16) & 0xff);
                    pixels[index + 1] = (byte) ((rgb >> 8) & 0xff);
                    pixels[index + 2] = (byte) (rgb & 0xff);
                    pixels[index + 3] = (byte) 255;
                }
            }
            return RawImageData.capture(pixels, width, height, 32);
        }
    }
}
