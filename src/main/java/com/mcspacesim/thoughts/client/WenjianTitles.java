package com.mcspacesim.thoughts.client;

/** Loaded only after a compatible optional client API has been found. */
final class WenjianTitles {
    private WenjianTitles() {}
    static void install() {
        wenjian.api.ReadingTitles.subscribe(ThoughtClient::rememberFile);
    }
}
