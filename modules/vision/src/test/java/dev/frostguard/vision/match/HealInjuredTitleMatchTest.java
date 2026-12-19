package dev.frostguard.vision.match;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;

class HealInjuredTitleMatchTest {

    private static final int THRESHOLD = 85;
    private static final PointData TITLE_TL = new PointData(180, 200);
    private static final PointData TITLE_BR = new PointData(540, 310);
    private static final PointData CANCEL_TL = new PointData(540, 720);
    private static final PointData CANCEL_BR = new PointData(640, 810);
    private static final PointData BUTTON_TL = new PointData(490, 800);
    private static final PointData BUTTON_BR = new PointData(685, 905);
    private static final PointData HEALING_TL = new PointData(100, 730);
    private static final PointData HEALING_BR = new PointData(280, 810);
    private static final PointData SPEEDUP_TL = new PointData(60, 200);
    private static final PointData SPEEDUP_BR = new PointData(520, 360);

    @BeforeAll
    static void loadNative() throws Exception {
        OpenCvPatternLocator.loadNativeLibrary();
    }

    @Test
    void matchesTitleAndCancelMinusOnHealingDialog() throws Exception {
        RawImageData frame = loadFrame("infirmary/heal-injured-healing.png");
        ImageSearchResultData title = OpenCvPatternLocator.locatePattern(
                frame, TemplatesEnum.HEAL_INJURED_TITLE.getTemplate(),
                TITLE_TL, TITLE_BR, THRESHOLD);
        ImageSearchResultData cancel = OpenCvPatternLocator.locatePattern(
                frame, TemplatesEnum.HEAL_INJURED_CANCEL.getTemplate(),
                CANCEL_TL, CANCEL_BR, 80);
        assertTrue(title.isFound(), "Heal Injured title should match, score=" + title.getMatchScore());
        assertTrue(cancel.isFound(), "Red minus should match, score=" + cancel.getMatchScore());
    }

    @Test
    void matchesHealButtonOnIdleDialogAndHelpOnHealingDialog() throws Exception {
        RawImageData idle = loadFrame("infirmary/heal-injured-idle.png");
        ImageSearchResultData heal = OpenCvPatternLocator.locatePattern(
                idle, TemplatesEnum.HEAL_INJURED_HEAL_BUTTON.getTemplate(),
                BUTTON_TL, BUTTON_BR, THRESHOLD);
        ImageSearchResultData idleHelp = OpenCvPatternLocator.locatePattern(
                idle, TemplatesEnum.HEAL_INJURED_HELP_BUTTON.getTemplate(),
                BUTTON_TL, BUTTON_BR, THRESHOLD);
        assertTrue(heal.isFound(), "Idle Heal button should match, score=" + heal.getMatchScore());
        assertFalse(idleHelp.isFound(), "Idle dialog must not match Help, score=" + idleHelp.getMatchScore());

        RawImageData healing = loadFrame("infirmary/heal-injured-healing.png");
        ImageSearchResultData help = OpenCvPatternLocator.locatePattern(
                healing, TemplatesEnum.HEAL_INJURED_HELP_BUTTON.getTemplate(),
                BUTTON_TL, BUTTON_BR, THRESHOLD);
        ImageSearchResultData healingHeal = OpenCvPatternLocator.locatePattern(
                healing, TemplatesEnum.HEAL_INJURED_HEAL_BUTTON.getTemplate(),
                BUTTON_TL, BUTTON_BR, THRESHOLD);
        assertTrue(help.isFound(), "Healing Help button should match, score=" + help.getMatchScore());
        assertFalse(healingHeal.isFound(),
                "Healing dialog must not match Heal, score=" + healingHeal.getMatchScore());
    }

    @Test
    void rejectsBlankFrameWithoutHealDialog() throws Exception {
        RawImageData frame = loadFrame("infirmary/blank.png");
        ImageSearchResultData title = OpenCvPatternLocator.locatePattern(
                frame, TemplatesEnum.HEAL_INJURED_TITLE.getTemplate(),
                TITLE_TL, TITLE_BR, THRESHOLD);
        ImageSearchResultData heal = OpenCvPatternLocator.locatePattern(
                frame, TemplatesEnum.HEAL_INJURED_HEAL_BUTTON.getTemplate(),
                BUTTON_TL, BUTTON_BR, THRESHOLD);
        ImageSearchResultData help = OpenCvPatternLocator.locatePattern(
                frame, TemplatesEnum.HEAL_INJURED_HELP_BUTTON.getTemplate(),
                BUTTON_TL, BUTTON_BR, THRESHOLD);
        assertFalse(title.isFound(), "Blank frame must not match Heal Injured, score=" + title.getMatchScore());
        assertFalse(heal.isFound(), "Blank frame must not match Heal, score=" + heal.getMatchScore());
        assertFalse(help.isFound(), "Blank frame must not match Help, score=" + help.getMatchScore());
        ImageSearchResultData speedup = OpenCvPatternLocator.locatePattern(
                frame, TemplatesEnum.HEAL_INJURED_SPEEDUP.getTemplate(),
                SPEEDUP_TL, SPEEDUP_BR, THRESHOLD);
        assertFalse(speedup.isFound(),
                "Blank frame must not match Troop Healing Speedup, score=" + speedup.getMatchScore());
    }

    @Test
    void matchesLiveHealingLabelAndRejectsIdleDialog() throws Exception {
        RawImageData live = loadFrame("infirmary/heal-injured-healing-live.png");
        ImageSearchResultData healing = OpenCvPatternLocator.locatePattern(
                live, TemplatesEnum.HEAL_INJURED_HEALING.getTemplate(),
                HEALING_TL, HEALING_BR, 80);
        assertTrue(healing.isFound(),
                "Live Healing label should match, score=" + healing.getMatchScore());

        RawImageData idle = loadFrame("infirmary/heal-injured-idle.png");
        ImageSearchResultData idleHealing = OpenCvPatternLocator.locatePattern(
                idle, TemplatesEnum.HEAL_INJURED_HEALING.getTemplate(),
                HEALING_TL, HEALING_BR, 80);
        assertFalse(idleHealing.isFound(),
                "Idle dialog must not match Healing, score=" + idleHealing.getMatchScore());
    }

    @Test
    void matchesSpeedupTitleAndRejectsHealInjuredDialog() throws Exception {
        RawImageData speedupFrame = loadFrame("infirmary/heal-injured-speedup.png");
        ImageSearchResultData speedup = OpenCvPatternLocator.locatePattern(
                speedupFrame, TemplatesEnum.HEAL_INJURED_SPEEDUP.getTemplate(),
                SPEEDUP_TL, SPEEDUP_BR, THRESHOLD);
        ImageSearchResultData title = OpenCvPatternLocator.locatePattern(
                speedupFrame, TemplatesEnum.HEAL_INJURED_TITLE.getTemplate(),
                TITLE_TL, TITLE_BR, THRESHOLD);
        assertTrue(speedup.isFound(),
                "Troop Healing Speedup title should match, score=" + speedup.getMatchScore());
        assertFalse(title.isFound(),
                "Speedup window must not match Heal Injured title, score=" + title.getMatchScore());

        RawImageData idle = loadFrame("infirmary/heal-injured-idle.png");
        ImageSearchResultData idleSpeedup = OpenCvPatternLocator.locatePattern(
                idle, TemplatesEnum.HEAL_INJURED_SPEEDUP.getTemplate(),
                SPEEDUP_TL, SPEEDUP_BR, THRESHOLD);
        assertFalse(idleSpeedup.isFound(),
                "Idle Heal Injured must not match speedup, score=" + idleSpeedup.getMatchScore());

        RawImageData healing = loadFrame("infirmary/heal-injured-healing-live.png");
        ImageSearchResultData healingSpeedup = OpenCvPatternLocator.locatePattern(
                healing, TemplatesEnum.HEAL_INJURED_SPEEDUP.getTemplate(),
                SPEEDUP_TL, SPEEDUP_BR, THRESHOLD);
        assertFalse(healingSpeedup.isFound(),
                "Healing dialog must not match speedup, score=" + healingSpeedup.getMatchScore());
    }

    private static RawImageData loadFrame(String resource) throws Exception {
        try (InputStream in = HealInjuredTitleMatchTest.class.getClassLoader().getResourceAsStream(resource)) {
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
