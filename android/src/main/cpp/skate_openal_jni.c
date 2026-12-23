// The JNI side of OpenAlJni: one function per call AndroidAudioDevice makes, plain AL/ALC/EFX underneath.
// Every EFX and extension enum comes from OpenAL Soft's headers, so Kotlin passes only the core AL values the engine
// already names (Al.kt).
#include <jni.h>
#include <stdint.h>
#include <AL/al.h>
#include <AL/alc.h>
#include <AL/alext.h>
#include <AL/efx.h>

#define FN(name) Java_com_pafoid_skate_android_audio_OpenAlJni_##name

static jlong handle(const void *pointer) { return (jlong) (intptr_t) pointer; }

// ALC

JNIEXPORT jlong JNICALL FN(alcOpenDevice)(JNIEnv *env, jobject self) {
    return handle(alcOpenDevice(NULL));
}

JNIEXPORT jlong JNICALL FN(alcCreateContext)(JNIEnv *env, jobject self, jlong device) {
    return handle(alcCreateContext((ALCdevice *) (intptr_t) device, NULL));
}

JNIEXPORT jboolean JNICALL FN(alcMakeContextCurrent)(JNIEnv *env, jobject self, jlong context) {
    return alcMakeContextCurrent((ALCcontext *) (intptr_t) context) == ALC_TRUE;
}

JNIEXPORT jlong JNICALL FN(alcGetCurrentContext)(JNIEnv *env, jobject self) {
    return handle(alcGetCurrentContext());
}

JNIEXPORT void JNICALL FN(alcDestroyContext)(JNIEnv *env, jobject self, jlong context) {
    alcDestroyContext((ALCcontext *) (intptr_t) context);
}

JNIEXPORT jboolean JNICALL FN(alcCloseDevice)(JNIEnv *env, jobject self, jlong device) {
    return alcCloseDevice((ALCdevice *) (intptr_t) device) == ALC_TRUE;
}

JNIEXPORT jboolean JNICALL FN(loopbackPresent)(JNIEnv *env, jobject self) {
    return alcIsExtensionPresent(NULL, "ALC_SOFT_loopback") == ALC_TRUE;
}

JNIEXPORT jlong JNICALL FN(loopbackOpenDevice)(JNIEnv *env, jobject self) {
    return handle(alcLoopbackOpenDeviceSOFT(NULL));
}

JNIEXPORT jlong JNICALL FN(loopbackCreateContext)(JNIEnv *env, jobject self, jlong device, jint sampleRate) {
    ALCdevice *loopback = (ALCdevice *) (intptr_t) device;
    if (alcIsRenderFormatSupportedSOFT(loopback, sampleRate, ALC_STEREO_SOFT, ALC_FLOAT_SOFT) != ALC_TRUE) return 0;
    const ALCint attributes[] = {
        ALC_FREQUENCY, sampleRate,
        ALC_FORMAT_CHANNELS_SOFT, ALC_STEREO_SOFT,
        ALC_FORMAT_TYPE_SOFT, ALC_FLOAT_SOFT,
        0,
    };
    return handle(alcCreateContext(loopback, attributes));
}

JNIEXPORT void JNICALL FN(loopbackRender)(JNIEnv *env, jobject self, jlong device, jfloatArray out, jint frames) {
    jfloat *samples = (*env)->GetFloatArrayElements(env, out, NULL);
    if (samples == NULL) return;
    alcRenderSamplesSOFT((ALCdevice *) (intptr_t) device, samples, frames);
    (*env)->ReleaseFloatArrayElements(env, out, samples, 0);
}

JNIEXPORT jboolean JNICALL FN(efxPresent)(JNIEnv *env, jobject self) {
    ALCcontext *context = alcGetCurrentContext();
    if (context == NULL) return JNI_FALSE;
    ALCdevice *device = alcGetContextsDevice(context);
    return device != NULL && alcIsExtensionPresent(device, "ALC_EXT_EFX") == ALC_TRUE;
}

JNIEXPORT jint JNICALL FN(alGetError)(JNIEnv *env, jobject self) {
    return alGetError();
}

// Listener

JNIEXPORT void JNICALL FN(listenerPosition)(JNIEnv *env, jobject self, jfloat x, jfloat y, jfloat z) {
    alListener3f(AL_POSITION, x, y, z);
}

JNIEXPORT void JNICALL FN(listenerVelocity)(JNIEnv *env, jobject self, jfloat x, jfloat y, jfloat z) {
    alListener3f(AL_VELOCITY, x, y, z);
}

JNIEXPORT void JNICALL FN(listenerOrientation)(JNIEnv *env, jobject self, jfloat fx, jfloat fy, jfloat fz,
                                               jfloat ux, jfloat uy, jfloat uz) {
    const ALfloat orientation[6] = {fx, fy, fz, ux, uy, uz};
    alListenerfv(AL_ORIENTATION, orientation);
}

JNIEXPORT void JNICALL FN(disableDistanceModel)(JNIEnv *env, jobject self) {
    alDistanceModel(AL_NONE);
}

JNIEXPORT void JNICALL FN(alDopplerFactor)(JNIEnv *env, jobject self, jfloat factor) {
    alDopplerFactor(factor);
}

JNIEXPORT void JNICALL FN(alSpeedOfSound)(JNIEnv *env, jobject self, jfloat speed) {
    alSpeedOfSound(speed);
}

// Sources

JNIEXPORT jint JNICALL FN(alGenSource)(JNIEnv *env, jobject self) {
    ALuint id = 0;
    alGenSources(1, &id);
    return (jint) id;
}

JNIEXPORT void JNICALL FN(alDeleteSource)(JNIEnv *env, jobject self, jint id) {
    ALuint source = (ALuint) id;
    alDeleteSources(1, &source);
}

JNIEXPORT void JNICALL FN(alSourcei)(JNIEnv *env, jobject self, jint id, jint param, jint value) {
    alSourcei((ALuint) id, param, value);
}

JNIEXPORT void JNICALL FN(alSourcef)(JNIEnv *env, jobject self, jint id, jint param, jfloat value) {
    alSourcef((ALuint) id, param, value);
}

JNIEXPORT void JNICALL FN(alSource3f)(JNIEnv *env, jobject self, jint id, jint param, jfloat x, jfloat y, jfloat z) {
    alSource3f((ALuint) id, param, x, y, z);
}

JNIEXPORT jint JNICALL FN(alGetSourcei)(JNIEnv *env, jobject self, jint id, jint param) {
    ALint value = 0;
    alGetSourcei((ALuint) id, param, &value);
    return value;
}

JNIEXPORT void JNICALL FN(alSourcePlay)(JNIEnv *env, jobject self, jint id) { alSourcePlay((ALuint) id); }

JNIEXPORT void JNICALL FN(alSourcePause)(JNIEnv *env, jobject self, jint id) { alSourcePause((ALuint) id); }

JNIEXPORT void JNICALL FN(alSourceStop)(JNIEnv *env, jobject self, jint id) { alSourceStop((ALuint) id); }

JNIEXPORT void JNICALL FN(alSourceQueueBuffer)(JNIEnv *env, jobject self, jint source, jint buffer) {
    ALuint id = (ALuint) buffer;
    alSourceQueueBuffers((ALuint) source, 1, &id);
}

JNIEXPORT jint JNICALL FN(alSourceUnqueueBuffer)(JNIEnv *env, jobject self, jint source) {
    ALuint id = 0;
    alSourceUnqueueBuffers((ALuint) source, 1, &id);
    return (jint) id;
}

// Buffers

JNIEXPORT jint JNICALL FN(alGenBuffer)(JNIEnv *env, jobject self) {
    ALuint id = 0;
    alGenBuffers(1, &id);
    return (jint) id;
}

JNIEXPORT void JNICALL FN(alDeleteBuffer)(JNIEnv *env, jobject self, jint id) {
    ALuint buffer = (ALuint) id;
    alDeleteBuffers(1, &buffer);
}

JNIEXPORT void JNICALL FN(bufferShorts)(JNIEnv *env, jobject self, jint buffer, jint format, jshortArray pcm,
                                        jint offset, jint count, jint rate) {
    jshort *data = (*env)->GetPrimitiveArrayCritical(env, pcm, NULL);
    if (data == NULL) return;
    alBufferData((ALuint) buffer, format, data + offset, count * (ALsizei) sizeof(jshort), rate);
    (*env)->ReleasePrimitiveArrayCritical(env, pcm, data, JNI_ABORT);
}

JNIEXPORT void JNICALL FN(bufferBytes)(JNIEnv *env, jobject self, jint buffer, jint format, jbyteArray bytes,
                                       jint offset, jint count, jint rate) {
    jbyte *data = (*env)->GetPrimitiveArrayCritical(env, bytes, NULL);
    if (data == NULL) return;
    alBufferData((ALuint) buffer, format, data + offset, count, rate);
    (*env)->ReleasePrimitiveArrayCritical(env, bytes, data, JNI_ABORT);
}

JNIEXPORT void JNICALL FN(bufferDirect)(JNIEnv *env, jobject self, jint buffer, jint format, jobject direct,
                                        jint byteOffset, jint byteCount, jint rate) {
    char *data = (*env)->GetDirectBufferAddress(env, direct);
    if (data == NULL) return;
    alBufferData((ALuint) buffer, format, data + byteOffset, byteCount, rate);
}

JNIEXPORT jint JNICALL FN(bufferRate)(JNIEnv *env, jobject self, jint buffer) {
    ALint rate = 0;
    alGetBufferi((ALuint) buffer, AL_FREQUENCY, &rate);
    return rate;
}

/** Frames in the buffer, or -1 when it holds no data (no channels or bits). */
JNIEXPORT jlong JNICALL FN(bufferFrames)(JNIEnv *env, jobject self, jint buffer) {
    ALint channels = 0, bits = 0, size = 0;
    alGetBufferi((ALuint) buffer, AL_CHANNELS, &channels);
    alGetBufferi((ALuint) buffer, AL_BITS, &bits);
    alGetBufferi((ALuint) buffer, AL_SIZE, &size);
    ALint bytesPerFrame = channels * bits / 8;
    if (bytesPerFrame <= 0) return -1;
    return (jlong) size / bytesPerFrame;
}

JNIEXPORT jboolean JNICALL FN(setLoopPoints)(JNIEnv *env, jobject self, jint buffer, jint start, jint end) {
    if (alIsExtensionPresent("AL_SOFT_loop_points") != AL_TRUE) return JNI_FALSE;
    alGetError();
    const ALint points[2] = {start, end};
    alBufferiv((ALuint) buffer, AL_LOOP_POINTS_SOFT, points);
    return alGetError() == AL_NO_ERROR;
}

// EFX

JNIEXPORT jint JNICALL FN(efxGenSlot)(JNIEnv *env, jobject self) {
    ALuint id = 0;
    alGenAuxiliaryEffectSlots(1, &id);
    return (jint) id;
}

JNIEXPORT void JNICALL FN(efxDeleteSlot)(JNIEnv *env, jobject self, jint slot) {
    ALuint id = (ALuint) slot;
    alDeleteAuxiliaryEffectSlots(1, &id);
}

JNIEXPORT jint JNICALL FN(efxGenReverb)(JNIEnv *env, jobject self) {
    ALuint id = 0;
    alGenEffects(1, &id);
    alEffecti(id, AL_EFFECT_TYPE, AL_EFFECT_REVERB);
    return (jint) id;
}

JNIEXPORT void JNICALL FN(efxSetReverb)(JNIEnv *env, jobject self, jint effect, jfloat density, jfloat diffusion,
                                        jfloat gain, jfloat gainHF, jfloat decayTime, jfloat reflectionsGain,
                                        jfloat lateReverbGain) {
    ALuint id = (ALuint) effect;
    alEffectf(id, AL_REVERB_DENSITY, density);
    alEffectf(id, AL_REVERB_DIFFUSION, diffusion);
    alEffectf(id, AL_REVERB_GAIN, gain);
    alEffectf(id, AL_REVERB_GAINHF, gainHF);
    alEffectf(id, AL_REVERB_DECAY_TIME, decayTime);
    alEffectf(id, AL_REVERB_REFLECTIONS_GAIN, reflectionsGain);
    alEffectf(id, AL_REVERB_LATE_REVERB_GAIN, lateReverbGain);
}

JNIEXPORT void JNICALL FN(efxDeleteEffect)(JNIEnv *env, jobject self, jint effect) {
    ALuint id = (ALuint) effect;
    alDeleteEffects(1, &id);
}

JNIEXPORT void JNICALL FN(efxAttach)(JNIEnv *env, jobject self, jint slot, jint effect) {
    alAuxiliaryEffectSloti((ALuint) slot, AL_EFFECTSLOT_EFFECT, effect);
}

JNIEXPORT jint JNICALL FN(efxGenLowPass)(JNIEnv *env, jobject self) {
    ALuint id = 0;
    alGenFilters(1, &id);
    alFilteri(id, AL_FILTER_TYPE, AL_FILTER_LOWPASS);
    return (jint) id;
}

JNIEXPORT void JNICALL FN(efxSetLowPass)(JNIEnv *env, jobject self, jint filter, jfloat gain, jfloat gainHF) {
    alFilterf((ALuint) filter, AL_LOWPASS_GAIN, gain);
    alFilterf((ALuint) filter, AL_LOWPASS_GAINHF, gainHF);
}

JNIEXPORT void JNICALL FN(efxDeleteFilter)(JNIEnv *env, jobject self, jint filter) {
    ALuint id = (ALuint) filter;
    alDeleteFilters(1, &id);
}

JNIEXPORT void JNICALL FN(efxDirectFilter)(JNIEnv *env, jobject self, jint source, jint filter) {
    alSourcei((ALuint) source, AL_DIRECT_FILTER, filter);
}

JNIEXPORT void JNICALL FN(efxSend)(JNIEnv *env, jobject self, jint source, jint slot, jint filter) {
    alSource3i((ALuint) source, AL_AUXILIARY_SEND_FILTER, slot, 0, filter);
}
