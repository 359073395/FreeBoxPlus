package io.knifer.freebox.handler.impl;

import cn.hutool.core.text.StrPool;
import com.google.common.net.HttpHeaders;
import io.knifer.freebox.constant.BaseValues;
import io.knifer.freebox.handler.M3u8TsProxyHandler;
import io.knifer.freebox.util.HttpUtil;
import io.knifer.freebox.util.UrlUtil;
import io.knifer.freebox.util.hls.HLSUtil;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.tuple.Pair;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Proxies HLS segment URLs that use non-standard file extensions, and keeps
 * locally cached master playlists valid by resolving child playlist URLs.
 *
 * @author Knifer
 */
@Slf4j
public class BadM3u8TsProxyHandler implements M3u8TsProxyHandler {

    private static final Pattern HLS_URI_ATTR_PATTERN = Pattern.compile("URI=\"([^\"]+)\"");

    @Override
    public Pair<Boolean, String> handle(String m3u8Url, String content, String proxyUrlPrefix) {
        List<String> lines = List.of(content.split("\n"));
        String baseUrl = UrlUtil.getParent(m3u8Url);
        Pair<Boolean, String> result;

        if (HLSUtil.isMasterPlaylist(lines)) {
            result = processMasterPlaylist(lines, baseUrl, proxyUrlPrefix);
            if (!result.getLeft()) {
                result = Pair.of(false, content);
            }
        } else {
            result = processSinglePlaylist(lines, baseUrl, proxyUrlPrefix);
        }
        log.info("fixed bad m3u8: {}", result.getLeft());

        return result;
    }

    private Pair<Boolean, String> processMasterPlaylist(
            List<String> lines,
            String baseUrl,
            String proxyUrlPrefix
    ) {
        List<String> processedMasterLines = new ArrayList<>(lines.size());
        List<String> processedSubPlaylistContents = new ArrayList<>();
        boolean hasModifiedMaster = false;
        boolean hasModifiedSubPlaylist = false;
        boolean nextLineIsSubPlaylist = false;
        String subPlaylistFullUrl;
        String subPlaylistContent;
        Pair<Boolean, String> result;

        for (String line : lines) {
            if (nextLineIsSubPlaylist && isUrlLine(line)) {
                subPlaylistFullUrl = UrlUtil.resolveRelative(line, baseUrl);
                if (!subPlaylistFullUrl.equals(line)) {
                    hasModifiedMaster = true;
                }
                processedMasterLines.add(subPlaylistFullUrl);
                nextLineIsSubPlaylist = false;
                try {
                    subPlaylistContent = HttpUtil.getAsync(
                            subPlaylistFullUrl,
                            HttpHeaders.USER_AGENT,
                            BaseValues.USER_AGENT
                    ).get(6, TimeUnit.SECONDS);
                    if (StringUtils.isBlank(subPlaylistContent)) {
                        log.warn("subPlaylist is empty, url={}", subPlaylistFullUrl);
                        continue;
                    }
                    result = processSinglePlaylist(
                            List.of(subPlaylistContent.split("\n")),
                            UrlUtil.getParent(subPlaylistFullUrl),
                            proxyUrlPrefix
                    );
                    if (result.getLeft()) {
                        hasModifiedSubPlaylist = true;
                    }
                    processedSubPlaylistContents.add(result.getRight());
                } catch (Exception e) {
                    log.error("process subPlaylist failed, url={}", subPlaylistFullUrl, e);
                }

                continue;
            }
            processedMasterLines.add(line);
            nextLineIsSubPlaylist = line.startsWith("#EXT-X-STREAM-INF:");
        }
        if (hasModifiedSubPlaylist) {

            return Pair.of(true, mergeSubPlaylists(processedSubPlaylistContents));
        }

        return Pair.of(hasModifiedMaster, StringUtils.join(processedMasterLines, StrPool.LF));
    }

    private Pair<Boolean, String> processSinglePlaylist(List<String> lines, String baseUrl, String proxyUrlPrefix) {
        List<String> processedLines = new ArrayList<>(lines.size());
        boolean hasModified = false;
        String processedLine;

        for (String line : lines) {
            processedLine = processLine(line, baseUrl, proxyUrlPrefix);
            if (!processedLine.equals(line) && !hasModified) {
                hasModified = true;
            }
            processedLines.add(processedLine);
        }

        return Pair.of(hasModified, StringUtils.join(processedLines, StrPool.LF));
    }

    private String processLine(String line, String baseUrl, String proxyUrlPrefix) {
        String url;

        if (!isUrlLine(line)) {

            return processUriAttributes(line, baseUrl);
        }
        url = UrlUtil.resolveRelative(line, baseUrl);

        return url.toLowerCase().contains(".ts") ?
                url :
                proxyUrlPrefix + URLEncoder.encode(url, StandardCharsets.UTF_8);
    }

    private String processUriAttributes(String line, String baseUrl) {
        Matcher matcher = HLS_URI_ATTR_PATTERN.matcher(line);
        StringBuffer result = new StringBuffer();
        String uri;
        String resolvedUri;

        while (matcher.find()) {
            uri = matcher.group(1);
            if (
                    StringUtils.isBlank(uri) ||
                            uri.startsWith("data:") ||
                            uri.startsWith("http://") ||
                            uri.startsWith("https://")
            ) {
                matcher.appendReplacement(result, Matcher.quoteReplacement(matcher.group()));
                continue;
            }
            resolvedUri = UrlUtil.resolveRelative(uri, baseUrl);
            matcher.appendReplacement(result, Matcher.quoteReplacement("URI=\"" + resolvedUri + "\""));
        }
        matcher.appendTail(result);

        return result.toString();
    }

    private boolean isUrlLine(String line) {
        return StringUtils.isNotBlank(line) && !line.startsWith("#");
    }

    private String mergeSubPlaylists(List<String> subPlaylistContents) {
        List<String> mergedLines;
        boolean isFirstPlaylist;
        List<String> lines;
        boolean inHeader;

        if (subPlaylistContents.isEmpty()) {

            return StringUtils.EMPTY;
        }
        mergedLines = new ArrayList<>();
        isFirstPlaylist = true;
        for (String content : subPlaylistContents) {
            if (StringUtils.isBlank(content)) {
                continue;
            }
            lines = List.of(content.split("\n"));
            inHeader = true;
            for (String line : lines) {
                if (inHeader && line.startsWith("#EXTINF:")) {
                    inHeader = false;
                }
                if (inHeader) {
                    if (isFirstPlaylist) {
                        mergedLines.add(line);
                    }
                    continue;
                }
                mergedLines.add(line);
            }
            isFirstPlaylist = false;
        }

        return StringUtils.join(mergedLines, StrPool.LF);
    }
}
