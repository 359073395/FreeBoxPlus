package io.knifer.freebox.util;

import lombok.experimental.UtilityClass;
import org.apache.commons.lang3.StringUtils;

import javax.annotation.Nullable;
import java.net.URI;

/**
 * Url相关工具类
 *
 * @author Knifer
 */
@UtilityClass
public class UrlUtil {

    @Nullable
    public String getParent(String url) {
        int lastSlashIdx = url.lastIndexOf('/');

        return lastSlashIdx != -1 ? url.substring(0, lastSlashIdx + 1) : null;
    }

    public String resolveRelative(String relativeUrl, String baseUrl) {
        if (
                StringUtils.isBlank(baseUrl) ||
                StringUtils.isBlank(relativeUrl) ||
                relativeUrl.startsWith("http://") ||
                relativeUrl.startsWith("https://")
        ) {

            return relativeUrl;
        }
        try {

            return URI.create(baseUrl).resolve(relativeUrl).toString();
        } catch (Exception ignored) {
            baseUrl = StringUtils.appendIfMissing(baseUrl, "/");
            baseUrl = StringUtils.removeEnd(baseUrl, "/");
            relativeUrl = StringUtils.removeStart(relativeUrl, "/");

            return baseUrl + "/" + relativeUrl;
        }
    }
}
