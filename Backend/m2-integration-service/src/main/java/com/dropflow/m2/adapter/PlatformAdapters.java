package com.dropflow.m2.adapter;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.dropflow.m2.domain.Platform;

/** Registre des adaptateurs : ajouter une plateforme (TikTok Shop…) = ajouter un @Component PlatformAdapter. */
@Component
public class PlatformAdapters {

    private final Map<Platform, PlatformAdapter> byPlatform = new EnumMap<>(Platform.class);

    public PlatformAdapters(List<PlatformAdapter> adapters) {
        adapters.forEach(adapter -> byPlatform.put(adapter.platform(), adapter));
    }

    public PlatformAdapter forPlatform(Platform platform) {
        PlatformAdapter adapter = byPlatform.get(platform);
        if (adapter == null) {
            throw new IllegalStateException("Aucun adaptateur pour la plateforme " + platform);
        }
        return adapter;
    }
}
