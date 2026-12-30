#include <android/bitmap.h>
#include <jni.h>
#include <vector>

#include "glass.h"

namespace {
class Pixels {
public:
    Pixels(JNIEnv* env, jobject bitmap) : env_(env), bitmap_(bitmap) {
        AndroidBitmapInfo info{};
        void* data = nullptr;
        if (!bitmap || AndroidBitmap_getInfo(env, bitmap, &info) != 0) return;
        if (info.format != ANDROID_BITMAP_FORMAT_RGBA_8888) return;
        if (AndroidBitmap_lockPixels(env, bitmap, &data) != 0) return;
        image = {static_cast<uint8_t*>(data), static_cast<int>(info.width), static_cast<int>(info.height),
                 static_cast<int>(info.stride)};
    }
    ~Pixels() { if (image.px) AndroidBitmap_unlockPixels(env_, bitmap_); }
    Pixels(const Pixels&) = delete;
    Pixels& operator=(const Pixels&) = delete;
    explicit operator bool() const { return image.px != nullptr; }
    gen::Image image{nullptr, 0, 0, 0};
private:
    JNIEnv* env_;
    jobject bitmap_;
};
} // namespace

extern "C" {

JNIEXPORT void JNICALL Java_com_moratv_glass_NativeGlass_blur(JNIEnv* env, jclass, jobject bitmap, jint radius) {
    Pixels p(env, bitmap);
    if (p) gen::blur(p.image, radius);
}

JNIEXPORT void JNICALL Java_com_moratv_glass_NativeGlass_vivid(JNIEnv* env, jclass, jobject bitmap, jfloat saturation, jfloat brightness) {
    Pixels p(env, bitmap);
    if (p) gen::vivid(p.image, saturation, brightness);
}

JNIEXPORT jboolean JNICALL Java_com_moratv_glass_NativeGlass_refract(
        JNIEnv* env, jclass, jobject src, jobject dst,
        jfloat x, jfloat y, jfloat scale, jfloat radius, jfloat depth, jfloat refraction, jfloat dispersion) {
    Pixels s(env, src), d(env, dst);
    if (!s || !d) return JNI_FALSE;
    gen::refract(s.image, d.image, {x, y, scale, radius, depth, refraction, dispersion});
    return JNI_TRUE;
}

JNIEXPORT void JNICALL Java_com_moratv_glass_NativeGlass_mesh(JNIEnv* env, jclass, jobject dst, jintArray colors, jint seed) {
    Pixels d(env, dst);
    const jsize n = env->GetArrayLength(colors);
    if (!d || n == 0) return;
    std::vector<jint> c(n);
    env->GetIntArrayRegion(colors, 0, n, c.data());
    gen::mesh(d.image, reinterpret_cast<const uint32_t*>(c.data()), n, static_cast<uint32_t>(seed));
}

JNIEXPORT void JNICALL Java_com_moratv_glass_NativeGlass_net(
        JNIEnv* env, jclass,
        jfloat w, jfloat h, jfloat radius, jfloat depth, jfloat refraction, jfloat dispersion, jfloat edge,
        jfloatArray at, jfloatArray plain, jfloatArray red, jfloatArray blue, jintArray light) {
    float p[4][gen::kPoints * 2];
    uint32_t l[gen::kPoints];
    gen::net({w, h, radius, depth, refraction, dispersion, edge}, p[0], p[1], p[2], p[3], l);
    jfloatArray to[] = {at, plain, red, blue};
    for (int i = 0; i < 4 && !env->ExceptionCheck(); ++i) env->SetFloatArrayRegion(to[i], 0, gen::kPoints * 2, p[i]);
    if (!env->ExceptionCheck()) env->SetIntArrayRegion(light, 0, gen::kPoints, reinterpret_cast<const jint*>(l));
}

} // extern "C"