package com.mcserver.discordbot.game.ops;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class LagFinderTest {

    private static StackTraceElement at(String loader, String type) {
        return new StackTraceElement(loader, null, null, type, "run", null, 1);
    }

    @Test
    void theInnermostPluginIsNamed() {
        Map<String, String> jars = Map.of("Shop-2.1.jar", "Shop", "Slow.jar", "Slow");
        StackTraceElement[] stack = {at("app", "java.util.HashMap"), at("Slow.jar", "a.Slow"), at("app", "net.minecraft.world.entity.Mob"), at("Shop-2.1.jar", "b.Shop")};
        assertEquals("Slow", LagFinder.pluginOf(stack, jars));
        assertNull(LagFinder.pluginOf(new StackTraceElement[]{at(null, "java.lang.Object")}, jars));
    }

    @Test
    void minecraftIsReadFromTheOutside() {
        assertEquals("creatures", LagFinder.partOf(new StackTraceElement[]{at(null, "ca.spottedleaf.moonrise.patches.chunk_system.Look"),
                at(null, "net.minecraft.world.entity.Mob"), at(null, "net.minecraft.server.level.ServerLevel")}));
        assertEquals("machines", LagFinder.partOf(new StackTraceElement[]{at(null, "net.minecraft.world.level.block.entity.HopperBlockEntity"),
                at(null, "net.minecraft.world.level.chunk.LevelChunk$BoundTickingBlockEntity")}));
        assertEquals("other", LagFinder.partOf(new StackTraceElement[]{at(null, "net.minecraft.server.MinecraftServer")}));
    }
}
