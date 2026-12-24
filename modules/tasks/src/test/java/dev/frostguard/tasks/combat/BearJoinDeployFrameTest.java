package dev.frostguard.tasks.combat;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.nav.CommonGameAreas;
import dev.frostguard.vision.match.OpenCvPatternLocator;

class BearJoinDeployFrameTest {

    @BeforeAll
    static void loadNative() throws Exception {
        OpenCvPatternLocator.loadNativeLibrary();
    }

    @Test
    void findsDeployOnTheRightSideOfTheJoinFormation() throws Exception {
        RawImageData frame = load("bearhunt/join-formation.png");
        AreaData deployArea = CommonGameAreas.BEAR_JOIN_DEPLOY_AREA;
        ImageSearchResultData hit = OpenCvPatternLocator.locatePattern(
                frame,
                TemplatesEnum.BEAR_DEPLOY_BUTTON.getTemplate(),
                deployArea.topLeft(),
                deployArea.bottomRight(),
                90);
        assertTrue(hit.isFound(), "Deploy should match the measured right-side button, score="
                + hit.getMatchScore());
        assertTrue(hit.getPoint().getX() > CommonGameAreas.RALLY_BOTTOM_BUTTON_BAR.bottomRight().getX(),
                "Deploy sits to the right of the Equalize bar");
    }

    @Test
    void leftBottomBarDoesNotContainTheJoinDeployButton() throws Exception {
        RawImageData frame = load("bearhunt/join-formation.png");
        AreaData leftBar = CommonGameAreas.RALLY_BOTTOM_BUTTON_BAR;
        ImageSearchResultData hit = OpenCvPatternLocator.locatePattern(
                frame,
                TemplatesEnum.BEAR_DEPLOY_BUTTON.getTemplate(),
                leftBar.topLeft(),
                leftBar.bottomRight(),
                90);
        assertFalse(hit.isFound(), "RALLY_BOTTOM_BUTTON_BAR ends before Deploy, score="
                + hit.getMatchScore());
    }

    private static RawImageData load(String resource) throws IOException {
        try (InputStream in = BearJoinDeployFrameTest.class.getClassLoader().getResourceAsStream(resource)) {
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
