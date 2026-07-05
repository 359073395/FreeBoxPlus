package io.knifer.freebox.util.catvod;

import cn.hutool.core.codec.Base64;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import lombok.experimental.UtilityClass;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * 接口配置相关工具类
 *
 * @author Knifer
 */
@Slf4j
@UtilityClass
public class ApiConfigUtil {

    private final String BASE58_ALPHABET = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz";
    private final String BUILT_IN_APP_YS_V2_API = "csp_AppYsV2";

    /**
     * 解析接口配置json文本
     * @param content 获取来的配置文本
     * @return json
     */
    public String parseApiConfigJson(String content) {
        String[] contentSplits;

        content = stripBom(StringUtils.trimToEmpty(content));
        if (StringUtils.isBlank(content) || content.startsWith("{")) {

            return normalizeSupportedConfigJson(content);
        }
        // 有的站点（如饭太硬）返回的是“图片+Base64格式的json”，需要额外处理一下
        contentSplits = content.split("\\*\\*", 2);
        if (contentSplits.length != 2) {

            return parseBase58ConfigJson(content);
        }

        try {

            return normalizeSupportedConfigJson(Base64.decodeStr(contentSplits[1]));
        } catch (Exception e) {
            log.info("base64 decode failed", e);

            return StringUtils.EMPTY;
        }
    }

    private String parseBase58ConfigJson(String content) {
        String decoded;

        try {
            decoded = decodeBase58(content);
        } catch (Exception e) {
            log.info("base58 decode failed", e);

            return content;
        }
        decoded = StringUtils.trimToEmpty(decoded);
        if (decoded.startsWith("{")) {
            log.info("base58 config decoded");

            return normalizeSupportedConfigJson(decoded);
        }

        return content;
    }

    private String normalizeSupportedConfigJson(String json) {
        JsonObject rootObj;
        JsonObject convertedObj;
        boolean converted = false;

        json = stripBom(StringUtils.trimToEmpty(json));
        if (!json.startsWith("{")) {
            return json;
        }
        try {
            rootObj = JsonParser.parseString(json).getAsJsonObject();
        } catch (Exception e) {
            return json;
        }
        if (rootObj.has("sites") || rootObj.has("spider")) {
            return json;
        }
        convertedObj = new JsonObject();
        if (rootObj.has("api_site") && rootObj.get("api_site").isJsonObject()) {
            JsonArray sites = convertMoonTvPlusApiSites(rootObj.getAsJsonObject("api_site"));

            if (!sites.isEmpty()) {
                convertedObj.add("sites", sites);
                converted = true;
            }
        }
        if (rootObj.has("lives") && rootObj.get("lives").isJsonObject()) {
            JsonArray lives = convertMoonTvPlusLives(rootObj.getAsJsonObject("lives"));

            if (!lives.isEmpty()) {
                convertedObj.add("lives", lives);
                converted = true;
            }
        }
        if (converted) {
            log.info("MoonTVPlus subscription config converted");

            return convertedObj.toString();
        }

        return json;
    }

    private JsonArray convertMoonTvPlusApiSites(JsonObject apiSitesObj) {
        JsonArray sites = new JsonArray();
        Set<String> usedKeys = new HashSet<>();
        int index = 0;

        for (Map.Entry<String, JsonElement> entry : apiSitesObj.entrySet()) {
            JsonObject siteObj;
            JsonObject sourceObj;
            String api;
            String key;
            String name;

            if (!entry.getValue().isJsonObject()) {
                continue;
            }
            siteObj = entry.getValue().getAsJsonObject();
            api = getString(siteObj, "api");
            if (StringUtils.isBlank(api)) {
                continue;
            }
            key = uniqueSourceKey(getString(siteObj, "key"), entry.getKey(), index++, usedKeys);
            name = StringUtils.defaultIfBlank(getString(siteObj, "name"), key);
            sourceObj = new JsonObject();
            sourceObj.addProperty("key", key);
            sourceObj.addProperty("name", name);
            sourceObj.addProperty("type", 3);
            sourceObj.addProperty("api", BUILT_IN_APP_YS_V2_API);
            sourceObj.addProperty("searchable", 1);
            sourceObj.addProperty("quickSearch", 1);
            sourceObj.addProperty("filterable", 0);
            sourceObj.addProperty("ext", api);
            sites.add(sourceObj);
        }

        return sites;
    }

    private JsonArray convertMoonTvPlusLives(JsonObject livesObj) {
        JsonArray lives = new JsonArray();

        for (Map.Entry<String, JsonElement> entry : livesObj.entrySet()) {
            JsonObject liveObj;
            JsonObject targetObj;
            String url;

            if (!entry.getValue().isJsonObject()) {
                continue;
            }
            liveObj = entry.getValue().getAsJsonObject();
            url = getString(liveObj, "url");
            if (StringUtils.isBlank(url)) {
                continue;
            }
            targetObj = new JsonObject();
            targetObj.addProperty("name", StringUtils.defaultIfBlank(getString(liveObj, "name"), entry.getKey()));
            targetObj.addProperty("url", url);
            addIfNotBlank(targetObj, "ua", getString(liveObj, "ua"));
            addIfNotBlank(targetObj, "epg", getString(liveObj, "epg"));
            lives.add(targetObj);
        }

        return lives;
    }

    private String uniqueSourceKey(String preferredKey, String fallbackKey, int index, Set<String> usedKeys) {
        String baseKey = StringUtils.defaultIfBlank(preferredKey, fallbackKey);
        String key;
        int suffix = 1;

        baseKey = baseKey.replaceAll("[^A-Za-z0-9_-]", "_");
        baseKey = StringUtils.defaultIfBlank(baseKey, "moontv_site_" + index);
        key = baseKey;
        while (usedKeys.contains(key)) {
            key = baseKey + "_" + suffix++;
        }
        usedKeys.add(key);

        return key;
    }

    private String getString(JsonObject obj, String key) {
        JsonElement elm = obj.get(key);

        return elm == null || elm.isJsonNull() ? StringUtils.EMPTY : elm.getAsString();
    }

    private void addIfNotBlank(JsonObject obj, String key, String value) {
        if (StringUtils.isNotBlank(value)) {
            obj.addProperty(key, value);
        }
    }

    private String stripBom(String text) {
        return StringUtils.removeStart(text, "\uFEFF");
    }

    private String decodeBase58(String encoded) {
        byte[] input58;
        byte[] decoded;
        int zeroCount = 0;
        int outputStart;

        if (StringUtils.isBlank(encoded)) {
            return StringUtils.EMPTY;
        }
        input58 = new byte[encoded.length()];
        for (int i = 0; i < encoded.length(); i++) {
            int digit = BASE58_ALPHABET.indexOf(encoded.charAt(i));

            if (digit < 0) {
                throw new IllegalArgumentException("invalid base58 character: " + encoded.charAt(i));
            }
            input58[i] = (byte) digit;
        }
        while (zeroCount < input58.length && input58[zeroCount] == 0) {
            zeroCount++;
        }
        decoded = new byte[encoded.length()];
        outputStart = decoded.length;
        for (int inputStart = zeroCount; inputStart < input58.length;) {
            decoded[--outputStart] = divmod(input58, inputStart, 58, 256);
            if (input58[inputStart] == 0) {
                inputStart++;
            }
        }
        while (outputStart < decoded.length && decoded[outputStart] == 0) {
            outputStart++;
        }

        return new String(Arrays.copyOfRange(decoded, outputStart - zeroCount, decoded.length), StandardCharsets.UTF_8);
    }

    private byte divmod(byte[] number, int firstDigit, int base, int divisor) {
        int remainder = 0;

        for (int i = firstDigit; i < number.length; i++) {
            int digit = number[i] & 0xFF;
            int temp = remainder * base + digit;

            number[i] = (byte) (temp / divisor);
            remainder = temp % divisor;
        }

        return (byte) remainder;
    }
}
