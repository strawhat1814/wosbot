package dev.frostguard.tasks.combat;

import java.awt.image.BufferedImage;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.vision.color.GameColors;
import dev.frostguard.vision.color.PixelStats;
import dev.frostguard.vision.convert.ImageConverter;

/**
 * A War join {@code +} is tappable only while it is green. The plus template
 * still matches a grey {@code +} above threshold 90, so colour decides
 * joinability. A live grey crop scored 0.93 with zero vivid-green pixels; a
 * green crop had more than 1,500.
 */
final class BearJoinPlusGate {

    static final int MIN_GREEN_PIXELS = 80;

    private BearJoinPlusGate() {
    }

    static boolean isJoinableGreen(RawImageData frame, ImageSearchResultData match) {
        if (frame == null || match == null || !match.isFound() || !match.hasMatchedArea()) {
            return false;
        }
        return isJoinableGreen(ImageConverter.toBufferedImage(frame), match.getMatchedArea());
    }

    static boolean isJoinableGreen(BufferedImage frame, AreaData plusArea) {
        if (frame == null || plusArea == null) {
            return false;
        }
        return PixelStats.count(frame, plusArea, GameColors::isVividGreen) >= MIN_GREEN_PIXELS;
    }
}
