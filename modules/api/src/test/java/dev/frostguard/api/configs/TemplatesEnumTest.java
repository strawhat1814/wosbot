package dev.frostguard.api.configs;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TemplatesEnumTest {

    @Test
    void mapsBackpackButtonToShippedAssetName() {
        assertEquals(
                "/templates/home/bottombar/backpackButton.png",
                TemplatesEnum.GAME_HOME_BOTTOM_BAR_BACKPACK_BUTTON.resourcePath());
    }

    @Test
    void mapsArenaSidebarIconsToShippedAssetNames() {
        assertEquals(
                "/templates/sidebar/dailyArena.png",
                TemplatesEnum.SIDEBAR_DAILY_ARENA.resourcePath());
        assertEquals(
                "/templates/sidebar/dailyArena3.png",
                TemplatesEnum.SIDEBAR_DAILY_ARENA_3.resourcePath());
    }

    @Test
    void mapsAllianceWarTitleToShippedAssetName() {
        assertEquals(
                "/templates/alliance/allianceWarTitle.png",
                TemplatesEnum.ALLIANCE_WAR_TITLE.resourcePath());
    }

    @Test
    void mapsHealAndHelpButtonsToShippedAssetNames() {
        assertEquals(
                "/templates/infirmary/healInjuredHealButton.png",
                TemplatesEnum.HEAL_INJURED_HEAL_BUTTON.resourcePath());
        assertEquals(
                "/templates/infirmary/healInjuredHelpButton.png",
                TemplatesEnum.HEAL_INJURED_HELP_BUTTON.resourcePath());
        assertEquals(
                "/templates/infirmary/healSpeedupTitle.png",
                TemplatesEnum.HEAL_INJURED_SPEEDUP.resourcePath());
    }

}
