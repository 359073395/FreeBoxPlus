package io.knifer.freebox.service;

import io.knifer.freebox.model.domain.*;
import io.knifer.freebox.spider.builtin.BuiltInAppYsV2Spider;
import io.knifer.freebox.util.CollectionUtil;
import io.knifer.freebox.util.HttpUtil;
import lombok.extern.slf4j.Slf4j;
import okhttp3.Request;
import okhttp3.Response;
import org.apache.commons.lang3.StringUtils;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.jar.JarEntry;
import java.util.jar.JarInputStream;

/**
 * 分析TVBox/CatVod配置是否适合PC直连，或需要安卓端桥接。
 *
 * @author Codex
 */
@Slf4j
public class BridgeSourceAnalyzer {

    private static final String MD5_SEPARATOR = ";md5;";

    public BridgeSourceAnalysisResult analyze(String configUrl, FreeBoxApiConfig apiConfig) {
        List<String> diagnostics = new ArrayList<>();
        BridgeSourceAnalysisResult result = new BridgeSourceAnalysisResult();
        List<FreeBoxSourceBean> sites;
        String spider;
        String resolvedSpiderUrl;

        result.setConfigUrl(configUrl);
        result.setDiagnostics(diagnostics);
        if (apiConfig == null) {
            return invalid(result, "配置解析失败。");
        }
        sites = Objects.requireNonNullElse(apiConfig.getSites(), List.of());
        result.setName(resolveName(configUrl, sites));
        if (CollectionUtil.isEmpty(sites) && CollectionUtil.isEmpty(apiConfig.getLives())) {
            return invalid(result, "配置中没有站点或直播数据。");
        }
        if (CollectionUtil.isEmpty(sites)) {
            diagnostics.add("配置仅包含直播数据，可作为PC直连源导入。");
            result.setStatus(BridgeSourceAnalysisStatus.PC_DIRECT);

            return result;
        }
        if (hasOnlyJsSites(sites)) {
            diagnostics.add("站点使用JS Spider，可作为PC直连源导入。");
            result.setStatus(BridgeSourceAnalysisStatus.PC_DIRECT);

            return result;
        }
        if (hasBuiltInAppYsV2Sites(sites)) {
            diagnostics.add("配置包含FreeBox Plus内置支持的csp_AppYsV2采集站点，将作为PC直连源导入；其他安卓Spider站点会在桌面端隐藏。");
            result.setStatus(BridgeSourceAnalysisStatus.PC_DIRECT);

            return result;
        }
        spider = StringUtils.trimToEmpty(apiConfig.getSpider());
        if (StringUtils.isBlank(spider)) {
            diagnostics.add("配置包含type=3站点，但没有提供Spider文件。");
            result.setStatus(BridgeSourceAnalysisStatus.ANDROID_BRIDGE_REQUIRED);

            return result;
        }
        resolvedSpiderUrl = resolveSpiderUrl(configUrl, spider);
        result.setResolvedSpiderUrl(resolvedSpiderUrl);
        if (StringUtils.endsWithIgnoreCase(getSpiderPath(spider), ".js")) {
            diagnostics.add("Spider指向JS文件，可作为PC直连源导入。");
            result.setStatus(BridgeSourceAnalysisStatus.PC_DIRECT);

            return result;
        }
        if (StringUtils.isBlank(resolvedSpiderUrl)) {
            diagnostics.add("Spider地址无法解析，建议通过安卓端配对桥接。");
            result.setStatus(BridgeSourceAnalysisStatus.ANDROID_BRIDGE_REQUIRED);

            return result;
        }
        if (!isSupportedSpiderLocation(resolvedSpiderUrl)) {
            diagnostics.add("Spider地址不是http/file/assets支持形态，建议通过安卓端配对桥接。");
            result.setStatus(BridgeSourceAnalysisStatus.ANDROID_BRIDGE_REQUIRED);

            return result;
        }

        return inspectJar(result, resolvedSpiderUrl, diagnostics);
    }

    public String resolveSpiderUrl(String configUrl, String spider) {
        String jar = getSpiderPath(spider);

        if (StringUtils.isBlank(jar)) {
            return StringUtils.EMPTY;
        }
        if (jar.startsWith("http") || jar.startsWith("file") || jar.startsWith("assets")) {
            return jar;
        }
        try {
            return new URI(configUrl.replace("file://", "file:/").replace("\\", "/"))
                    .resolve(jar)
                    .toString();
        } catch (URISyntaxException e) {
            log.warn("resolve spider url failed, configUrl={}, spider={}", configUrl, spider, e);

            return StringUtils.EMPTY;
        }
    }

    private BridgeSourceAnalysisResult inspectJar(
            BridgeSourceAnalysisResult result,
            String resolvedSpiderUrl,
            List<String> diagnostics
    ) {
        byte[] jarBytes = loadJarBytes(resolvedSpiderUrl);

        if (jarBytes.length == 0) {
            diagnostics.add("Spider Jar无法下载或读取，建议通过安卓端配对桥接。");
            result.setStatus(BridgeSourceAnalysisStatus.ANDROID_BRIDGE_REQUIRED);

            return result;
        }
        if (!isJar(jarBytes)) {
            diagnostics.add("Spider地址没有返回有效Jar文件，建议通过安卓端配对桥接。");
            result.setStatus(BridgeSourceAnalysisStatus.ANDROID_BRIDGE_REQUIRED);

            return result;
        }
        if (containsDex(jarBytes)) {
            diagnostics.add("Spider Jar包含classes.dex，是安卓端Spider，需要通过安卓端配对桥接。");
            result.setStatus(BridgeSourceAnalysisStatus.ANDROID_BRIDGE_REQUIRED);

            return result;
        }
        diagnostics.add("Spider Jar未发现dex文件，可作为PC直连源导入。");
        result.setStatus(BridgeSourceAnalysisStatus.PC_DIRECT);

        return result;
    }

    private BridgeSourceAnalysisResult invalid(BridgeSourceAnalysisResult result, String message) {
        result.setStatus(BridgeSourceAnalysisStatus.INVALID);
        result.setName("无效配置");
        result.setDiagnostics(List.of(message));

        return result;
    }

    private String resolveName(String configUrl, List<FreeBoxSourceBean> sites) {
        if (CollectionUtil.isNotEmpty(sites)) {
            FreeBoxSourceBean firstSite = sites.get(0);

            if (StringUtils.isNotBlank(firstSite.getName())) {
                return firstSite.getName();
            }
        }

        return configUrl;
    }

    private boolean hasOnlyJsSites(List<FreeBoxSourceBean> sites) {
        List<FreeBoxSourceBean> spiderSites = sites.stream()
                .filter(site -> site.getType() == 3)
                .toList();

        return CollectionUtil.isNotEmpty(spiderSites) &&
                spiderSites.stream().allMatch(site -> StringUtils.endsWithIgnoreCase(site.getApi(), ".js"));
    }

    private boolean hasBuiltInAppYsV2Sites(List<FreeBoxSourceBean> sites) {
        return sites.stream()
                .anyMatch(site ->
                        site.getType() == 3 &&
                                BuiltInAppYsV2Spider.API_NAME.equalsIgnoreCase(StringUtils.trimToEmpty(site.getApi())) &&
                                StringUtils.startsWithIgnoreCase(StringUtils.trimToEmpty(Objects.toString(site.getExt(), null)), "http")
                );
    }

    private boolean isSupportedSpiderLocation(String spiderUrl) {
        return spiderUrl.startsWith("http") || spiderUrl.startsWith("file") || spiderUrl.startsWith("assets");
    }

    private byte[] loadJarBytes(String spiderUrl) {
        if (spiderUrl.startsWith("file:///")) {
            try {
                return Files.readAllBytes(Path.of(URI.create(spiderUrl)));
            } catch (IOException | IllegalArgumentException e) {
                log.warn("read local spider jar failed, url={}", spiderUrl, e);

                return new byte[0];
            }
        }
        if (spiderUrl.startsWith("http")) {
            try (Response response = HttpUtil.getClient()
                    .newCall(new Request.Builder().url(HttpUtil.parseUrl(spiderUrl)).build())
                    .execute()) {
                if (!response.isSuccessful() || response.body() == null) {
                    return new byte[0];
                }

                return response.body().bytes();
            } catch (Exception e) {
                log.warn("download spider jar failed, url={}", spiderUrl, e);

                return new byte[0];
            }
        }
        if (spiderUrl.startsWith("assets://")) {
            try {
                return Files.readAllBytes(Path.of(spiderUrl.replace("assets://", StringUtils.EMPTY)));
            } catch (IOException e) {
                log.warn("read assets spider jar failed, url={}", spiderUrl, e);

                return new byte[0];
            }
        }

        return new byte[0];
    }

    private boolean isJar(byte[] bytes) {
        try (JarInputStream jarInputStream = new JarInputStream(new ByteArrayInputStream(bytes), false)) {
            return jarInputStream.getNextJarEntry() != null;
        } catch (IOException e) {
            return false;
        }
    }

    private boolean containsDex(byte[] bytes) {
        try (JarInputStream jarInputStream = new JarInputStream(new ByteArrayInputStream(bytes), false)) {
            JarEntry entry;
            String name;

            while ((entry = jarInputStream.getNextJarEntry()) != null) {
                name = entry.getName();
                if (name.endsWith(".dex") || name.contains("classes.dex")) {
                    return true;
                }
            }
        } catch (IOException e) {
            log.warn("inspect spider jar failed", e);

            return true;
        }

        return false;
    }

    private String getSpiderPath(String spider) {
        String[] texts = StringUtils.trimToEmpty(spider).split(MD5_SEPARATOR, 2);

        return texts.length == 0 ? StringUtils.EMPTY : texts[0].trim();
    }
}
