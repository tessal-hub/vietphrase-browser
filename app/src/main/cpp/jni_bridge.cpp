#include <jni.h>
#include <android/log.h>

#include "vp_engine.h"
#include "vpd_format.h"
#include "utf8_utils.h"

#include <cstring>
#include <sstream>
#include <string>
#include <vector>

namespace {

vp::VietPhraseEngine gEngine;

std::string jstringToUtf8(JNIEnv* env, jstring jstr) {
    if (!jstr) return "";
    // GetStringUTFChars returns Modified UTF-8; for BMP chars (including CJK & Vietnamese)
    // it matches standard UTF-8; use direct UTF-16 -> UTF-8 conversion for full Unicode safety!
    jsize len = env->GetStringLength(jstr);
    if (len == 0) return "";
    const jchar* chars = env->GetStringChars(jstr, nullptr);
    if (!chars) return "";

    std::string out;
    out.reserve(static_cast<size_t>(len) * 2);
    for (jsize i = 0; i < len; ++i) {
        uint32_t w1 = chars[i];
        if (w1 >= 0xD800 && w1 <= 0xDBFF && i + 1 < len) {
            uint32_t w2 = chars[i + 1];
            if (w2 >= 0xDC00 && w2 <= 0xDFFF) {
                uint32_t cp = 0x10000 + (((w1 - 0xD800) << 10) | (w2 - 0xDC00));
                vp::appendUtf8(cp, out);
                ++i;
                continue;
            }
        }
        vp::appendUtf8(w1, out);
    }
    env->ReleaseStringChars(jstr, chars);
    return out;
}

jstring utf8ToJstring(JNIEnv* env, const std::string& utf8) {
    if (utf8.empty()) return env->NewStringUTF("");
    std::vector<jchar> u16;
    u16.reserve(utf8.size());
    const auto* data = reinterpret_cast<const uint8_t*>(utf8.data());
    size_t pos = 0;
    while (pos < utf8.size()) {
        uint32_t cp = vp::nextCodepoint(data, utf8.size(), pos);
        if (cp <= 0xFFFF) {
            u16.push_back(static_cast<jchar>(cp));
        } else {
            uint32_t v = cp - 0x10000;
            u16.push_back(static_cast<jchar>(0xD800 + (v >> 10)));
            u16.push_back(static_cast<jchar>(0xDC00 + (v & 0x3FF)));
        }
    }
    return env->NewString(u16.data(), static_cast<jsize>(u16.size()));
}

inline int32_t readI32LE(const uint8_t* p) {
    uint32_t v = static_cast<uint32_t>(p[0]) |
                 (static_cast<uint32_t>(p[1]) << 8) |
                 (static_cast<uint32_t>(p[2]) << 16) |
                 (static_cast<uint32_t>(p[3]) << 24);
    return static_cast<int32_t>(v);
}

inline void writeI32LE(std::vector<uint8_t>& buf, int32_t val) {
    uint32_t v = static_cast<uint32_t>(val);
    buf.push_back(static_cast<uint8_t>(v & 0xFF));
    buf.push_back(static_cast<uint8_t>((v >> 8) & 0xFF));
    buf.push_back(static_cast<uint8_t>((v >> 16) & 0xFF));
    buf.push_back(static_cast<uint8_t>((v >> 24) & 0xFF));
}

} // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_vietphrase_browser_engine_NativeVietPhraseEngine_nativeCompileTxtToVpd(
    JNIEnv* env, jobject /*thiz*/,
    jstring txtPath, jstring vpdPath, jboolean preserveMultiSense
) {
    std::string txt = jstringToUtf8(env, txtPath);
    std::string vpd = jstringToUtf8(env, vpdPath);
    return static_cast<jlong>(vp::compileTxtToVpd(txt, vpd, preserveMultiSense == JNI_TRUE));
}

JNIEXPORT jboolean JNICALL
Java_com_vietphrase_browser_engine_NativeVietPhraseEngine_nativeLoadLayers(
    JNIEnv* env, jobject /*thiz*/,
    jstring vpVpdPath, jstring globalNamesVpdPath, jstring phienAmVpdPath
) {
    std::string vpPath = jstringToUtf8(env, vpVpdPath);
    std::string gnPath = jstringToUtf8(env, globalNamesVpdPath);
    std::string paPath = jstringToUtf8(env, phienAmVpdPath);
    return gEngine.loadLayers(vpPath, gnPath, paPath) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL
Java_com_vietphrase_browser_engine_NativeVietPhraseEngine_nativeLoadLuatNhan(
    JNIEnv* env, jobject /*thiz*/,
    jstring txtPath
) {
    std::string path = jstringToUtf8(env, txtPath);
    return static_cast<jint>(gEngine.loadLuatNhan(path));
}

JNIEXPORT jint JNICALL
Java_com_vietphrase_browser_engine_NativeVietPhraseEngine_nativeLoadT2S(
    JNIEnv* env, jobject /*thiz*/,
    jstring txtPath
) {
    std::string path = jstringToUtf8(env, txtPath);
    return static_cast<jint>(gEngine.loadT2S(path));
}

JNIEXPORT jstring JNICALL
Java_com_vietphrase_browser_engine_NativeVietPhraseEngine_nativeToSimplified(
    JNIEnv* env, jobject /*thiz*/,
    jstring text
) {
    std::string input = jstringToUtf8(env, text);
    return utf8ToJstring(env, gEngine.toSimplified(input));
}

JNIEXPORT jstring JNICALL
Java_com_vietphrase_browser_engine_NativeVietPhraseEngine_nativeToHanViet(
    JNIEnv* env, jobject /*thiz*/,
    jstring text
) {
    std::string input = jstringToUtf8(env, text);
    return utf8ToJstring(env, gEngine.toHanViet(input));
}

JNIEXPORT jint JNICALL
Java_com_vietphrase_browser_engine_NativeVietPhraseEngine_nativeSetStoryNames(
    JNIEnv* env, jobject /*thiz*/,
    jobjectArray keys, jobjectArray values
) {
    if (!keys || !values) {
        gEngine.clearStoryNames();
        return 0;
    }
    jsize kLen = env->GetArrayLength(keys);
    jsize vLen = env->GetArrayLength(values);
    jsize n = kLen < vLen ? kLen : vLen;
    std::vector<std::pair<std::string, std::string>> pairs;
    pairs.reserve(static_cast<size_t>(n));
    for (jsize i = 0; i < n; ++i) {
        auto jk = static_cast<jstring>(env->GetObjectArrayElement(keys, i));
        auto jv = static_cast<jstring>(env->GetObjectArrayElement(values, i));
        std::string k = jstringToUtf8(env, jk);
        std::string v = jstringToUtf8(env, jv);
        if (jk) env->DeleteLocalRef(jk);
        if (jv) env->DeleteLocalRef(jv);
        if (!k.empty() && !v.empty()) {
            pairs.emplace_back(std::move(k), std::move(v));
        }
    }
    return static_cast<jint>(gEngine.setStoryNames(pairs));
}

// Length-prefixed UTF-8 batch wire format (little-endian int32):
//   [count: int32] ([len_i: int32][utf8_bytes_i])*
JNIEXPORT jbyteArray JNICALL
Java_com_vietphrase_browser_engine_NativeVietPhraseEngine_nativeConvertBatch(
    JNIEnv* env, jobject /*thiz*/,
    jbyteArray inputBytes, jint modeFlags
) {
    if (!inputBytes) return env->NewByteArray(0);
    jsize inLen = env->GetArrayLength(inputBytes);
    if (inLen < 4) return env->NewByteArray(0);

    std::vector<uint8_t> raw(static_cast<size_t>(inLen));
    env->GetByteArrayRegion(inputBytes, 0, inLen, reinterpret_cast<jbyte*>(raw.data()));

    int32_t count = readI32LE(raw.data());
    if (count < 0 || count > 100000) return env->NewByteArray(0);

    std::vector<std::string> items;
    items.reserve(static_cast<size_t>(count));
    size_t cursor = 4;
    for (int32_t i = 0; i < count; ++i) {
        if (cursor + 4 > raw.size()) break;
        int32_t sLen = readI32LE(raw.data() + cursor);
        cursor += 4;
        if (sLen < 0 || cursor + static_cast<size_t>(sLen) > raw.size()) break;
        items.emplace_back(reinterpret_cast<const char*>(raw.data() + cursor), static_cast<size_t>(sLen));
        cursor += static_cast<size_t>(sLen);
    }

    std::vector<std::string> converted = gEngine.convertBatch(items, static_cast<uint32_t>(modeFlags));

    size_t estOut = 4;
    for (const auto& s : converted) estOut += 4 + s.size();
    std::vector<uint8_t> out;
    out.reserve(estOut);
    writeI32LE(out, static_cast<int32_t>(converted.size()));
    for (const auto& s : converted) {
        writeI32LE(out, static_cast<int32_t>(s.size()));
        out.insert(out.end(), s.begin(), s.end());
    }

    jbyteArray jOut = env->NewByteArray(static_cast<jsize>(out.size()));
    if (jOut && !out.empty()) {
        env->SetByteArrayRegion(jOut, 0, static_cast<jsize>(out.size()),
                                reinterpret_cast<const jbyte*>(out.data()));
    }
    return jOut;
}

JNIEXPORT jstring JNICALL
Java_com_vietphrase_browser_engine_NativeVietPhraseEngine_nativeConvertAligned(
    JNIEnv* env, jobject /*thiz*/,
    jstring text, jint modeFlags
) {
    std::string input = jstringToUtf8(env, text);
    vp::RenderResult res = gEngine.convertAligned(input, static_cast<uint32_t>(modeFlags));

    std::ostringstream oss;
    oss << "{\"text\":\"" << vp::jsonEscape(res.text) << "\",\"spans\":[";
    for (size_t i = 0; i < res.spans.size(); ++i) {
        const auto& sp = res.spans[i];
        if (i > 0) oss << ",";
        oss << "{"
            << "\"zhStart\":" << sp.zhStartUtf16 << ","
            << "\"zhEnd\":" << sp.zhEndUtf16 << ","
            << "\"zh\":\"" << vp::jsonEscape(sp.zhText) << "\","
            << "\"viStart\":" << sp.viStartUtf16 << ","
            << "\"viEnd\":" << sp.viEndUtf16 << ","
            << "\"vi\":\"" << vp::jsonEscape(sp.viText) << "\","
            << "\"layer\":" << static_cast<int>(sp.layer)
            << "}";
    }
    oss << "]}";
    return utf8ToJstring(env, oss.str());
}

JNIEXPORT jstring JNICALL
Java_com_vietphrase_browser_engine_NativeVietPhraseEngine_nativeLockNames(
    JNIEnv* env, jobject /*thiz*/,
    jstring text
) {
    std::string input = jstringToUtf8(env, text);
    vp::LockedTextResult locked = gEngine.lockNames(input);

    std::ostringstream oss;
    oss << "{\"lockedText\":\"" << vp::jsonEscape(locked.lockedText) << "\",\"bindings\":[";
    for (size_t i = 0; i < locked.bindings.size(); ++i) {
        const auto& b = locked.bindings[i];
        if (i > 0) oss << ",";
        oss << "{"
            << "\"token\":\"" << vp::jsonEscape(b.placeholder) << "\","
            << "\"zh\":\"" << vp::jsonEscape(b.zh) << "\","
            << "\"vi\":\"" << vp::jsonEscape(b.vi) << "\""
            << "}";
    }
    oss << "]}";
    return utf8ToJstring(env, oss.str());
}

JNIEXPORT jstring JNICALL
Java_com_vietphrase_browser_engine_NativeVietPhraseEngine_nativeGetStats(
    JNIEnv* env, jobject /*thiz*/
) {
    return utf8ToJstring(env, gEngine.getStatsJson());
}

} // extern "C"
