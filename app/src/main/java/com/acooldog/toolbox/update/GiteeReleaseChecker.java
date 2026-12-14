package com.acooldog.toolbox.update;

import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

public final class GiteeReleaseChecker {
    private static final String GITHUB_RELEASE_API = "https://api.github.com/repos/Xk233a/bupao/releases/latest";
    private static final String FALLBACK_MANIFEST_URL = "https://raw.githubusercontent.com/Xk233a/bupao/main/update.json";
    private static final String GITHUB_RELEASES_PAGE = "https://github.com/Xk233a/bupao/releases";
    private static final String TRUSTED_DOWNLOAD_PREFIX = GITHUB_RELEASES_PAGE + "/";

    private final OkHttpClient okHttpClient;

    public GiteeReleaseChecker(OkHttpClient okHttpClient) {
        this.okHttpClient = okHttpClient;
    }

    @Nullable
    public GiteeReleaseInfo fetchLatestRelease() throws Exception {
        Exception apiFailure = null;
        try {
            GiteeReleaseInfo release = parseGitHubRelease(fetchJson(
                    GITHUB_RELEASE_API,
                    "application/vnd.github+json"
            ));
            if (release != null) {
                return release;
            }
        } catch (Exception exception) {
            apiFailure = exception;
        }

        try {
            return parseFallbackManifest(fetchJson(FALLBACK_MANIFEST_URL, "application/json"));
        } catch (Exception fallbackFailure) {
            if (apiFailure != null) {
                fallbackFailure.addSuppressed(apiFailure);
            }
            throw fallbackFailure;
        }
    }

    private String fetchJson(String url, String accept) throws IOException {
        Request request = new Request.Builder()
                .url(url)
                .header("Accept", accept)
                .header("User-Agent", "PaDouBuPao")
                .get()
                .build();

        try (Response response = okHttpClient.newCall(request).execute()) {
            ResponseBody body = response.body();
            if (!response.isSuccessful() || body == null) {
                throw new IOException("HTTP " + response.code());
            }
            return body.string();
        }
    }

    @Nullable
    static GiteeReleaseInfo parseGitHubRelease(String content) throws Exception {
        JSONObject root = new JSONObject(content);
        String tagName = root.optString("tag_name", "").trim();
        if (root.optBoolean("prerelease") || !Version.stable(tagName)) {
            return null;
        }
        String releaseName = root.optString("name", tagName);
        String changelog = root.optString("body", "");

        String downloadUrl = "";
        JSONArray assets = root.optJSONArray("assets");
        if (assets != null) {
            for (int i = 0; i < assets.length(); i++) {
                JSONObject asset = assets.optJSONObject(i);
                if (asset == null) {
                    continue;
                }
                String name = asset.optString("name", "");
                String candidate = asset.optString("browser_download_url", "");
                if (name.endsWith(".apk") && isTrustedDownloadUrl(candidate)) {
                    downloadUrl = candidate;
                    break;
                }
            }
        }
        if (downloadUrl.isEmpty()) {
            downloadUrl = GITHUB_RELEASES_PAGE;
        }
        return new GiteeReleaseInfo(tagName, releaseName, changelog, downloadUrl);
    }

    @Nullable
    static GiteeReleaseInfo parseFallbackManifest(String content) throws Exception {
        JSONObject root = new JSONObject(content);
        String version = root.optString("version", "").trim();
        String downloadUrl = root.optString("download_url", "").trim();
        if (!Version.stable(version) || !isTrustedDownloadUrl(downloadUrl)) {
            return null;
        }
        return new GiteeReleaseInfo(
                version,
                root.optString("name", version),
                root.optString("body", ""),
                downloadUrl
        );
    }

    private static boolean isTrustedDownloadUrl(String url) {
        return url != null && url.startsWith(TRUSTED_DOWNLOAD_PREFIX) && url.endsWith(".apk");
    }

    public boolean isNewerThan(String latestVersion, String currentVersion) {
        Version latest = Version.parse(latestVersion);
        Version current = Version.parse(currentVersion);
        return latest != null && current != null && latest.compareTo(current) > 0;
    }

    private static final class Version implements Comparable<Version> {
        private static final java.util.regex.Pattern FORMAT = java.util.regex.Pattern.compile(
                "[vV]?([0-9]+[.][0-9]+[.][0-9]+)(?:-([0-9A-Za-z-]+(?:[.][0-9A-Za-z-]+)*))?"
                        + "(?:[+][0-9A-Za-z-]+(?:[.][0-9A-Za-z-]+)*)?");
        final String[] core;
        final String[] pre;

        Version(java.util.regex.Matcher match) {
            core = match.group(1).split("[.]");
            pre = match.group(2) == null ? new String[0] : match.group(2).split("[.]");
        }

        static Version parse(String value) {
            if (value == null || value.length() > 256) return null;
            java.util.regex.Matcher match = FORMAT.matcher(value.trim());
            if (!match.matches()) return null;
            Version parsed = new Version(match);
            for (String part : parsed.core) if (part.matches("0[0-9]+")) return null;
            for (String part : parsed.pre) if (part.matches("0[0-9]+")) return null;
            return parsed;
        }

        static boolean stable(String value) {
            Version parsed = parse(value);
            return parsed != null && parsed.pre.length == 0;
        }

        private static int compareParts(String[] a, String[] b) {
            for (int i = 0; i < Math.min(a.length, b.length); i++) {
                boolean an = a[i].matches("[0-9]+"), bn = b[i].matches("[0-9]+");
                if (an != bn) return an ? -1 : 1;
                if (an && a[i].length() != b[i].length()) return a[i].length() - b[i].length();
                int order = a[i].compareTo(b[i]);
                if (order != 0) return order;
            }
            return a.length - b.length;
        }

        @Override public int compareTo(Version other) {
            int order = compareParts(core, other.core);
            if (order != 0) return order;
            if (pre.length == 0 || other.pre.length == 0) return other.pre.length - pre.length;
            return compareParts(pre, other.pre);
        }
    }
}
