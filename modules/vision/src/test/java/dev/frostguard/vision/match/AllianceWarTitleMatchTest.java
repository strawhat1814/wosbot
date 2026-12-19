package dev.frostguard.vision.match;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AllianceWarTitleMatchTest {

    private static final int THRESHOLD = 90;
    private static final PointData TITLE_TL = new PointData(0, 0);
    private static final PointData TITLE_BR = new PointData(220, 90);

    @BeforeAll
    static void loadNative() throws Exception {
        OpenCvPatternLocator.loadNativeLibrary();
    }

    @Test
    void matchesWarTitleOnAllianceWarScreen() throws Exception {
        ImageSearchResultData hit = locate("alliancewar/war-ui-empty.png");
        assertTrue(hit.isFound(), "War title should match the Alliance War screen, score=" + hit.getMatchScore());
    }

    @Test
    void rejectsWorldHudWithoutWarTitle() throws Exception {
        ImageSearchResultData hit = locate("alliancewar/world-hud.png");
        assertFalse(hit.isFound(), "World HUD must not match the War title, score=" + hit.getMatchScore());
    }

    @Test
    void rejectsJoinFormationScreen() throws Exception {
        ImageSearchResultData hit = locate("alliancewar/join-formation.png");
        assertFalse(hit.isFound(), "Join formation must not match the War title, score=" + hit.getMatchScore());
    }

    private static ImageSearchResultData locate(String resource) throws Exception {
        RawImageData frame = loadFrame(resource);
        PointData bottomRight = new PointData(
                Math.min(TITLE_BR.getX(), frame.getWidth()),
                Math.min(TITLE_BR.getY(), frame.getHeight()));
        return OpenCvPatternLocator.locatePattern(
                frame,
                TemplatesEnum.ALLIANCE_WAR_TITLE.getTemplate(),
                TITLE_TL,
                bottomRight,
                THRESHOLD);
    }

    private static RawImageData loadFrame(String resource) throws Exception {
        try (InputStream in = AllianceWarTitleMatchTest.class.getClassLoader().getResourceAsStream(resource)) {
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
