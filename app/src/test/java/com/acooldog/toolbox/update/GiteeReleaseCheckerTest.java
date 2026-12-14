package com.acooldog.toolbox.update;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class GiteeReleaseCheckerTest {
    @Test public void handlesPrereleasesAndRejectsMalformedTags() throws Exception {
        GiteeReleaseChecker checker = new GiteeReleaseChecker(null);
        assertTrue(checker.isNewerThan("v3.2.0-beta.10", "v3.2.0-beta.2"));
        assertTrue(checker.isNewerThan("v3.2.0-rc", "v3.2.0-beta.10"));
        assertFalse(checker.isNewerThan("3.2.0+build.5", "3.2.0+build.1"));
        assertFalse(checker.isNewerThan("v9.2.0-beta.01", "3.1.0"));
        assertFalse(checker.isNewerThan("version9.x", "3.1.0"));
        assertNull(GiteeReleaseChecker.parseGitHubRelease("{\"tag_name\":\"v3.2.0-beta.1\"}"));
    }

    @Test
    public void comparesPublishedSemanticVersions() {
        GiteeReleaseChecker checker = new GiteeReleaseChecker(null);

        assertTrue(checker.isNewerThan("v2.4.1", "v2.4.0"));
        assertFalse(checker.isNewerThan("v2.4.1", "v2.4.1"));
        assertFalse(checker.isNewerThan("v2.3.9", "v2.4.0"));
    }

    @Test
    public void betaCanUpgradeToStableWithTheSameVersion() {
        GiteeReleaseChecker checker = new GiteeReleaseChecker(null);
        assertTrue(checker.isNewerThan("v3.2.0", "v3.2.0-beta.1"));
        assertFalse(checker.isNewerThan("v3.1.0", "v3.2.0-beta.1"));
        assertFalse(checker.isNewerThan("v3.2.0-beta.1", "v3.2.0"));
    }

    @Test
    public void parsesFallbackManifest() throws Exception {
        GiteeReleaseInfo release = GiteeReleaseChecker.parseFallbackManifest(
                "{\"version\":\"v2.4.1\",\"name\":\"release\",\"body\":\"notes\"," +
                        "\"download_url\":\"https://github.com/Xk233a/bupao/releases/latest/download/app.apk\"}"
        );

        assertEquals("v2.4.1", release.getTagName());
        assertEquals("notes", release.getChangelog());
    }

    @Test
    public void rejectsUntrustedFallbackDownload() throws Exception {
        assertNull(GiteeReleaseChecker.parseFallbackManifest(
                "{\"version\":\"v9.9.9\",\"download_url\":\"https://example.com/app.apk\"}"
        ));
    }

    @Test
    public void ignoresUntrustedApiAsset() throws Exception {
        GiteeReleaseInfo release = GiteeReleaseChecker.parseGitHubRelease(
                "{\"tag_name\":\"v2.4.1\",\"assets\":[{" +
                        "\"name\":\"app.apk\",\"browser_download_url\":\"https://example.com/app.apk\"}]}"
        );

        assertEquals("https://github.com/Xk233a/bupao/releases", release.getDownloadUrl());
    }
}
