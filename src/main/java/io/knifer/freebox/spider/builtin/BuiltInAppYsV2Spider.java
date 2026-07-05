package io.knifer.freebox.spider.builtin;

import com.google.gson.JsonObject;
import com.google.gson.JsonSyntaxException;
import io.knifer.freebox.model.common.catvod.Result;
import io.knifer.freebox.model.common.catvod.Vod;
import io.knifer.freebox.model.common.tvbox.SourceBean;
import io.knifer.freebox.model.s2c.GetCategoryContentDTO;
import io.knifer.freebox.model.s2c.GetDetailContentDTO;
import io.knifer.freebox.model.s2c.GetPlayerContentDTO;
import io.knifer.freebox.model.s2c.GetSearchContentDTO;
import io.knifer.freebox.util.HttpUtil;
import io.knifer.freebox.util.json.GsonUtil;
import jakarta.inject.Singleton;
import lombok.extern.slf4j.Slf4j;
import okhttp3.HttpUrl;
import okhttp3.Request;
import okhttp3.Response;
import org.apache.commons.lang3.StringUtils;

import javax.annotation.Nullable;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.Base64;
import java.util.stream.Collectors;

/**
 * Built-in parser for common csp_AppYsV2 / api.php/provide/vod sources.
 */
@Slf4j
@Singleton
public class BuiltInAppYsV2Spider {

    public static final String API_NAME = "csp_AppYsV2";
    public static final String AGGREGATE_SOURCE_KEY = "__freebox_plus_appysv2_home__";
    private static final String SEARCH_GROUP_PREFIX = "__freebox_plus_search_group__:";
    private static final String ID_SEPARATOR = "@@";
    private static final String SEARCH_GROUP_ITEM_SEPARATOR = "\n";
    private static final String DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36";
    private static final List<String> VERIFIED_PLAYABLE_SOURCE_KEY_ORDER = List.of(
            "iqiyizyapi_com",
            "iqiyizyapi.com",
            "dbzy_tv",
            "dbzy.tv",
            "mtzy_me",
            "mtzy.me",
            "ikunzy_com",
            "ikunzy.com",
            "www_maoyanzy_com",
            "maoyanzy.com",
            "360zy_com",
            "360zy.com",
            "www_moduzy_net",
            "moduzy.net",
            "ffzyapi.com",
            "bfzy.tv",
            "zuida_xyz",
            "zuida.xyz",
            "wujinzy_me",
            "wujinzy.me",
            "subozy.com",
            "p2100_net",
            "p2100.net",
            "www_ryzyw_com",
            "ryzyw.com",
            "zuidazy_co",
            "zuidazy.co",
            "wujinzy_com",
            "wujinzy.com",
            "yayazy3_com",
            "yayazy3.com",
            "suonizy_net",
            "suonizy.net",
            "kuaichezy_com",
            "kuaichezy.com",
            "shandianzy_com",
            "shandianzy.com",
            "yhzy_cc",
            "yhzy.cc"
    );
    private static final Set<String> VERIFIED_PLAYABLE_SOURCE_KEYS = Set.copyOf(VERIFIED_PLAYABLE_SOURCE_KEY_ORDER);
    private static final int HOME_SOURCE_LIMIT = 12;
    private static final int HOME_ITEM_LIMIT_PER_SOURCE = 8;
    private static final int SEARCH_SOURCE_LIMIT = 16;

    public boolean supports(SourceBean sourceBean) {
        return sourceBean != null &&
                API_NAME.equalsIgnoreCase(StringUtils.trimToEmpty(sourceBean.getApi())) &&
                StringUtils.startsWithIgnoreCase(StringUtils.trimToEmpty(sourceBean.getExt()), "http");
    }

    public boolean isAggregate(SourceBean sourceBean) {
        return sourceBean != null && AGGREGATE_SOURCE_KEY.equals(sourceBean.getKey());
    }

    public List<SourceBean> selectPlayableSources(List<SourceBean> sourceBeans) {
        return sourceBeans.stream()
                .filter(this::supports)
                .filter(this::isVerifiedPlayableNonAdult)
                .sorted(Comparator.comparingInt(this::verifiedSourceOrder))
                .toList();
    }

    public boolean isVerifiedPlayableNonAdult(SourceBean sourceBean) {
        String sourceName = sourceBean == null ? StringUtils.EMPTY : StringUtils.trimToEmpty(sourceBean.getName());

        return sourceBean != null &&
                VERIFIED_PLAYABLE_SOURCE_KEYS.contains(StringUtils.trimToEmpty(sourceBean.getKey())) &&
                !StringUtils.containsAny(sourceName, "\uD83D\uDD1E", "馃敒");
    }

    public SourceBean createAggregateSource() {
        SourceBean sourceBean = new SourceBean();

        sourceBean.setKey(AGGREGATE_SOURCE_KEY);
        sourceBean.setName("首页");
        sourceBean.setApi(API_NAME);
        sourceBean.setType(3);
        sourceBean.setSearchable(1);

        return sourceBean;
    }

    private int verifiedSourceOrder(SourceBean sourceBean) {
        String key = StringUtils.trimToEmpty(sourceBean.getKey());
        int index = VERIFIED_PLAYABLE_SOURCE_KEY_ORDER.indexOf(key);

        return index < 0 ? Integer.MAX_VALUE : index;
    }

    public Result getHomeContent(List<SourceBean> sourceBeans) {
        List<Vod> vods = new ArrayList<>();

        sourceBeans.stream()
                .filter(this::supports)
                .limit(HOME_SOURCE_LIMIT)
                .forEach(sourceBean -> {
                    Result result = fetch(sourceBean.getExt(), Map.of("ac", "videolist", "pg", "1"));

                    result.getList()
                            .stream()
                            .limit(HOME_ITEM_LIMIT_PER_SOURCE)
                            .map(vod -> markSource(vod, sourceBean))
                            .filter(Objects::nonNull)
                            .forEach(vods::add);
                });

        return Result.get().page(1, 1, vods.size(), vods.size()).vod(vods);
    }

    public Result getHomeContent(SourceBean sourceBean) {
        return fetch(sourceBean.getExt(), Map.of("ac", "list"));
    }

    public Result getCategoryContent(SourceBean sourceBean, GetCategoryContentDTO dto) {
        Map<String, String> params = new LinkedHashMap<>();

        params.put("ac", "videolist");
        params.put("t", dto.getTid());
        params.put("pg", StringUtils.defaultIfBlank(dto.getPage(), "1"));

        return fetch(sourceBean.getExt(), params);
    }

    public Result getDetailContent(SourceBean sourceBean, GetDetailContentDTO dto) {
        Result result = fetch(sourceBean.getExt(), Map.of("ac", "detail", "ids", decodeVodId(dto.getVodId())));

        if (!hasPlayableDetail(result)) {
            result = fetch(sourceBean.getExt(), Map.of("ac", "videolist", "ids", decodeVodId(dto.getVodId())));
        }

        return normalizeResultIds(result, sourceBean);
    }

    public Result getDetailContent(List<SourceBean> sourceBeans, GetDetailContentDTO dto) {
        Result groupedResult;
        SourceBean sourceBean = findEncodedSource(sourceBeans, dto.getVodId());

        if (isSearchGroupId(dto.getVodId())) {
            groupedResult = getGroupedDetailContent(sourceBeans, dto.getVodId());

            return groupedResult;
        }
        if (sourceBean == null) {
            return Result.get().page().vod(List.of());
        }

        return getDetailContent(sourceBean, dto);
    }

    public Result getSearchContent(SourceBean sourceBean, GetSearchContentDTO dto) {
        return normalizeResultIds(fetch(sourceBean.getExt(), Map.of("ac", "videolist", "wd", dto.getKeyword())), sourceBean);
    }

    public Result getSearchContent(List<SourceBean> sourceBeans, GetSearchContentDTO dto) {
        List<Vod> rawVods = new ArrayList<>();

        sourceBeans.stream()
                .filter(this::supports)
                .limit(SEARCH_SOURCE_LIMIT)
                .forEach(sourceBean -> {
                    Result result = fetch(sourceBean.getExt(), Map.of("ac", "videolist", "wd", dto.getKeyword()));

                    result.getList()
                            .stream()
                            .map(vod -> markSource(vod, sourceBean))
                            .filter(Objects::nonNull)
                            .forEach(rawVods::add);
                });

        List<Vod> groupedVods = groupSearchResults(rawVods, sourceBeans);

        return Result.get().page(1, 1, groupedVods.size(), groupedVods.size()).vod(groupedVods);
    }

    public JsonObject getPlayerContent(GetPlayerContentDTO dto) {
        JsonObject result = new JsonObject();
        JsonObject nameValuePairs = new JsonObject();
        JsonObject headers = new JsonObject();

        headers.addProperty("User-Agent", DEFAULT_USER_AGENT);
        nameValuePairs.addProperty("parse", 0);
        nameValuePairs.addProperty("url", dto.getVodId());
        nameValuePairs.add("header", headers);
        result.add("nameValuePairs", nameValuePairs);

        return result;
    }

    @Nullable
    public SourceBean findEncodedSource(List<SourceBean> sourceBeans, String encodedVodId) {
        String sourceKey = decodeSourceKey(encodedVodId);

        if (StringUtils.isBlank(sourceKey)) {
            return null;
        }

        return sourceBeans.stream()
                .filter(sourceBean -> sourceKey.equals(sourceBean.getKey()))
                .findFirst()
                .orElse(null);
    }

    public String decodeVodId(String encodedVodId) {
        String text = StringUtils.trimToEmpty(encodedVodId);
        String[] parts = text.split(ID_SEPARATOR, 2);

        return parts.length == 2 ? parts[1] : text;
    }

    @Nullable
    private String decodeSourceKey(String encodedVodId) {
        String[] parts = StringUtils.trimToEmpty(encodedVodId).split(ID_SEPARATOR, 2);

        return parts.length == 2 ? parts[0] : null;
    }

    private Result normalizeResultIds(Result result, SourceBean sourceBean) {
        result.getList().forEach(vod -> markSource(vod, sourceBean));

        return result;
    }

    private Result getGroupedDetailContent(List<SourceBean> sourceBeans, String groupVodId) {
        List<Vod> details = decodeSearchGroupIds(groupVodId)
                .stream()
                .map(vodId -> {
                    SourceBean sourceBean = findEncodedSource(sourceBeans, vodId);

                    if (sourceBean == null) {
                        return null;
                    }

                    return getDetailContent(sourceBean, GetDetailContentDTO.of(AGGREGATE_SOURCE_KEY, vodId))
                            .getList()
                            .stream()
                            .filter(vod -> StringUtils.isNotBlank(vod.getVodPlayUrl()))
                            .findFirst()
                            .orElse(null);
                })
                .filter(Objects::nonNull)
                .toList();

        if (details.isEmpty()) {
            return Result.get().page().vod(List.of());
        }

        return Result.get().page(1, 1, 1, 1).vod(mergeDetails(groupVodId, details, sourceBeans));
    }

    private Vod mergeDetails(String groupVodId, List<Vod> details, List<SourceBean> sourceBeans) {
        Vod first = details.get(0);
        Vod merged = new Vod();
        List<String> playFroms = new ArrayList<>();
        List<String> playUrls = new ArrayList<>();
        Set<String> usedFlags = new LinkedHashSet<>();

        merged.setVodId(groupVodId);
        merged.setVodName(first.getVodName());
        merged.setVodPic(first.getVodPic());
        merged.setVodYear(first.getVodYear());
        merged.setVodArea(first.getVodArea());
        merged.setTypeName(first.getTypeName());
        merged.setVodActor(first.getVodActor());
        merged.setVodDirector(first.getVodDirector());
        merged.setVodContent(first.getVodContent());
        merged.setVodRemarks("可用源 " + details.size() + " 个");
        merged.setVodTag("多源");
        details.forEach(vod -> appendPlayLines(vod, sourceBeans, playFroms, playUrls, usedFlags));
        merged.setVodPlayFrom(String.join("$$$", playFroms));
        merged.setVodPlayUrl(String.join("$$$", playUrls));

        return merged;
    }

    private void appendPlayLines(
            Vod vod,
            List<SourceBean> sourceBeans,
            List<String> playFroms,
            List<String> playUrls,
            Set<String> usedFlags
    ) {
        SourceBean sourceBean = findEncodedSource(sourceBeans, vod.getVodId());
        String sourceName = sourceBean == null ? decodeSourceKey(vod.getVodId()) : sourceBean.getName();
        String[] flags = StringUtils.split(vod.getVodPlayFrom(), "$$$");
        String[] urls = StringUtils.splitByWholeSeparator(vod.getVodPlayUrl(), "$$$");

        if (flags == null || urls == null) {
            return;
        }
        for (int i = 0; i < flags.length; i++) {
            String url = i < urls.length ? urls[i] : null;
            String flag;

            if (StringUtils.isBlank(url)) {
                continue;
            }
            flag = uniqueFlag(StringUtils.defaultIfBlank(sourceName, "未知源") + " · " + flags[i], usedFlags);
            playFroms.add(flag);
            playUrls.add(url);
        }
    }

    private String uniqueFlag(String flag, Set<String> usedFlags) {
        String result = flag;
        int suffix = 2;

        while (!usedFlags.add(result)) {
            result = flag + " " + suffix++;
        }

        return result;
    }

    List<Vod> groupSearchResults(List<Vod> vods, List<SourceBean> sourceBeans) {
        Map<String, List<Vod>> vodsByName = vods.stream()
                .filter(vod -> StringUtils.isNotBlank(vod.getVodName()))
                .collect(Collectors.groupingBy(
                        vod -> normalizeSearchTitle(vod.getVodName()),
                        LinkedHashMap::new,
                        Collectors.toList()
                ));

        return vodsByName.values()
                .stream()
                .map(group -> createSearchGroupVod(group, sourceBeans))
                .filter(Objects::nonNull)
                .toList();
    }

    private Vod createSearchGroupVod(List<Vod> group, List<SourceBean> sourceBeans) {
        Vod first = group.stream()
                .filter(vod -> StringUtils.isNotBlank(vod.getVodPic()))
                .findFirst()
                .orElse(group.get(0));
        List<String> groupIds = group.stream()
                .map(Vod::getVodId)
                .filter(StringUtils::isNotBlank)
                .distinct()
                .toList();
        List<String> sourceNames = groupIds.stream()
                .map(vodId -> {
                    SourceBean sourceBean = findEncodedSource(sourceBeans, vodId);

                    return sourceBean == null ? null : sourceBean.getName();
                })
                .filter(StringUtils::isNotBlank)
                .distinct()
                .toList();
        Vod result;

        if (groupIds.isEmpty()) {
            return null;
        }
        result = new Vod();
        result.setVodId(encodeSearchGroupIds(groupIds));
        result.setVodName(first.getVodName());
        result.setVodPic(first.getVodPic());
        result.setVodYear(first.getVodYear());
        result.setVodArea(first.getVodArea());
        result.setTypeName(first.getTypeName());
        result.setVodRemarks("可用源 " + groupIds.size() + " 个");
        result.setVodTag(sourceNames.size() + "源");

        return result;
    }

    String normalizeSearchTitle(String title) {
        return StringUtils.trimToEmpty(title)
                .replaceAll("[\\s　]+", "")
                .toLowerCase();
    }

    private boolean isSearchGroupId(String vodId) {
        return StringUtils.startsWith(vodId, SEARCH_GROUP_PREFIX);
    }

    private String encodeSearchGroupIds(List<String> vodIds) {
        String joined = String.join(SEARCH_GROUP_ITEM_SEPARATOR, vodIds);

        return SEARCH_GROUP_PREFIX + Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(joined.getBytes(StandardCharsets.UTF_8));
    }

    private List<String> decodeSearchGroupIds(String vodId) {
        String encoded = StringUtils.removeStart(StringUtils.trimToEmpty(vodId), SEARCH_GROUP_PREFIX);
        String decoded;

        try {
            decoded = new String(Base64.getUrlDecoder().decode(encoded), StandardCharsets.UTF_8);
        } catch (Exception e) {
            log.warn("decode search group id failed", e);

            return List.of();
        }

        return Arrays.stream(decoded.split(SEARCH_GROUP_ITEM_SEPARATOR))
                .filter(StringUtils::isNotBlank)
                .toList();
    }

    private boolean hasPlayableDetail(Result result) {
        return result != null &&
                result.getList()
                        .stream()
                        .anyMatch(vod -> StringUtils.isNotBlank(vod.getVodPlayUrl()));
    }

    @Nullable
    private Vod markSource(Vod vod, SourceBean sourceBean) {
        String vodId;

        if (vod == null || StringUtils.isBlank(vod.getVodId())) {
            return vod;
        }
        vodId = vod.getVodId();
        if (!StringUtils.startsWith(vodId, sourceBean.getKey() + ID_SEPARATOR)) {
            vod.setVodId(sourceBean.getKey() + ID_SEPARATOR + vodId);
        }
        if (StringUtils.isBlank(vod.getVodRemarks())) {
            vod.setVodRemarks(sourceBean.getName());
        } else {
            vod.setVodRemarks(sourceBean.getName() + " | " + vod.getVodRemarks());
        }

        return vod;
    }

    private Result fetch(String baseUrl, Map<String, String> params) {
        String url = buildUrl(baseUrl, params);
        String json;
        Result result;

        if (StringUtils.isBlank(url)) {
            return Result.get().page().vod(java.util.List.of());
        }
        json = get(url);
        if (StringUtils.isBlank(json)) {
            return Result.get().page().vod(java.util.List.of());
        }
        try {
            result = GsonUtil.fromJson(json, Result.class);
        } catch (JsonSyntaxException | IllegalStateException e) {
            log.warn(
                    "AppYsV2 response is not a JSON object, skip source. url={}, body={}",
                    url,
                    StringUtils.abbreviate(json, 200),
                    e
            );

            return Result.get().page().vod(java.util.List.of());
        }

        return result == null ? Result.get().page().vod(java.util.List.of()) : result;
    }

    @Nullable
    private String buildUrl(String baseUrl, Map<String, String> params) {
        HttpUrl parsedUrl = HttpUrl.parse(StringUtils.trimToEmpty(baseUrl));
        HttpUrl.Builder builder;

        if (parsedUrl == null) {
            return null;
        }
        builder = parsedUrl.newBuilder();
        params.forEach((key, value) -> {
            if (StringUtils.isNotBlank(value)) {
                builder.setQueryParameter(key, value);
            }
        });

        return builder.build().toString();
    }

    private String get(String url) {
        Request request = new Request.Builder()
                .url(url)
                .header("User-Agent", DEFAULT_USER_AGENT)
                .header("Accept", "application/json,text/plain,*/*")
                .build();

        try (Response response = HttpUtil.getClient().newCall(request).execute()) {
            if (!response.isSuccessful() || response.body() == null) {
                log.warn("AppYsV2 request failed, code={}, url={}", response.code(), url);

                return StringUtils.EMPTY;
            }

            return response.body().string();
        } catch (IOException e) {
            log.warn("AppYsV2 request error, url={}", url, e);

            return StringUtils.EMPTY;
        }
    }
}
