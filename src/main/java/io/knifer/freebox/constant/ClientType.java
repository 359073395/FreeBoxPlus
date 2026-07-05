package io.knifer.freebox.constant;

/**
 * 客户端类型
 *
 * @author Knifer
 */
public enum ClientType {

    /**
     * TVBox-K客户端
     */
    TVBOX_K,
    /**
     * PC端 猫影视/TVBox 源（json）
     */
    CATVOD_SPIDER,
    /**
     * 独立直播源（genre/m3u）
     */
    SINGLE_LIVE,
    /**
     * 需要安卓端配对桥接的TVBox源配置
     */
    ANDROID_BRIDGE
}
