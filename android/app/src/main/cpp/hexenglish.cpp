#include <jni.h>
#include <android/log.h>

#include <algorithm>
#include <atomic>
#include <chrono>
#include <new>
#include <string>
#include <vector>

#include "transcribe.h"
#include "transcribe/parakeet.h"

// Faster English dictation (Labs): NVIDIA's Parakeet TDT-CTC 110M through transcribe.cpp, on the CPU only, from the
// file ModelStore verified. The library is loaded only while that switch is on.

// The dictation the person discarded (✕, or Home's Cancel), by MicCapture's job number, as in hexspeech.cpp.
// transcribe.cpp asks before each stretch of speech it decodes, so a discarded dictation ends there.
static std::atomic<jlong> abandoned{0};
// Why the last load failed (transcribe_status), so the app can tell running out of memory from an unusable file.
static std::atomic<int> failure{TRANSCRIBE_OK};

extern "C" JNIEXPORT jlong JNICALL
Java_com_prxshetty_plume_speech_Parakeet_load(JNIEnv *env, jobject, jstring file, jint threads) {
    try {
        // Nothing transcribe.cpp logs reaches logcat: some of it names words it heard.
        static const bool quiet = [] { transcribe_log_set([](transcribe_log_level, const char *, void *) {}, nullptr); return true; }();
        (void) quiet;
        const char *path = env->GetStringUTFChars(file, nullptr);
        if (!path) { failure.store(TRANSCRIBE_ERR_OOM); return 0; }
        transcribe_model_load_params load;
        transcribe_model_load_params_init(&load);
        load.backend = TRANSCRIBE_BACKEND_CPU;
        transcribe_session_params options;
        transcribe_session_params_init(&options);
        options.n_threads = std::clamp<int>(threads, 1, 4);
        transcribe_session *session = nullptr;
        transcribe_status status = TRANSCRIBE_ERR_OOM;
        try {
            status = transcribe_open(path, &load, &options, &session);
        } catch (const std::bad_alloc &) {
            env->ReleaseStringUTFChars(file, path);
            failure.store(TRANSCRIBE_ERR_OOM);
            return 0;
        } catch (...) {
            env->ReleaseStringUTFChars(file, path);
            failure.store(-1);
            return 0;
        }
        env->ReleaseStringUTFChars(file, path);
        failure.store(status);
        return status == TRANSCRIBE_OK ? reinterpret_cast<jlong>(session) : 0;
    } catch (const std::bad_alloc &) {
        failure.store(TRANSCRIBE_ERR_OOM);
        return 0;
    } catch (...) {
        failure.store(-1);
        return 0;
    }
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_prxshetty_plume_speech_Parakeet_outOfMemory(JNIEnv *, jobject) { return failure.load() == TRANSCRIBE_ERR_OOM; }

extern "C" JNIEXPORT void JNICALL
Java_com_prxshetty_plume_speech_Parakeet_free(JNIEnv *, jobject, jlong handle) {
    try { transcribe_close(reinterpret_cast<transcribe_session *>(handle)); } catch (...) {}
}

extern "C" JNIEXPORT void JNICALL
Java_com_prxshetty_plume_speech_Parakeet_abort(JNIEnv *, jobject, jlong job) { abandoned.store(job); }

extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_prxshetty_plume_speech_Parakeet_decode(JNIEnv *env, jobject, jlong handle, jshortArray samples, jint count,
                                          jobjectArray vocabulary, jlong job) {
    try {
    auto session = reinterpret_cast<transcribe_session *>(handle);
    if (!session || !samples || count < 1 || count > env->GetArrayLength(samples)) return nullptr;
    std::vector<float> pcm(count);
    jshort page[2048];
    for (int i = 0; i < count; i += 2048) {
        const int n = std::min(2048, count - i);
        env->GetShortArrayRegion(samples, i, n, page);
        if (env->ExceptionCheck()) return nullptr;
        for (int j = 0; j < n; ++j) pcm[i + j] = page[j] / 32768.0f;
    }
    // Custom vocabulary: transcribe.cpp rescores Parakeet's reading of these terms, in priority order.
    std::vector<std::string> terms;
    const jsize n = vocabulary ? env->GetArrayLength(vocabulary) : 0;
    for (jsize i = 0; i < n; ++i) {
        auto term = static_cast<jstring>(env->GetObjectArrayElement(vocabulary, i));
        if (!term) continue;
        const char *chars = env->GetStringUTFChars(term, nullptr);
        if (chars) { terms.emplace_back(chars); env->ReleaseStringUTFChars(term, chars); }
        env->DeleteLocalRef(term);
        if (env->ExceptionCheck()) return nullptr;
    }
    std::vector<const char *> words;
    for (const auto &term : terms) words.push_back(term.c_str());
    transcribe_run_params params;
    transcribe_run_params_init(&params);
    params.vocabulary = words.empty() ? nullptr : words.data();
    params.n_vocabulary = static_cast<int32_t>(words.size());
    // Each word's start and end, for SentenceEnds (Kotlin): the text is the same with or without them, and they cost
    // no measurable time.
    params.timestamps = TRANSCRIBE_TIMESTAMPS_WORD;
    struct AbortGuard {
        transcribe_session *s;
        ~AbortGuard() { transcribe_set_abort_callback(s, nullptr, nullptr); }
    } clear_abort{session};
    transcribe_set_abort_callback(session, [](void *mine) { return abandoned.load() == *static_cast<const jlong *>(mine); }, &job);
#ifndef NDEBUG
    const auto started = std::chrono::steady_clock::now();
#endif
    const transcribe_status status = transcribe_run(session, pcm.data(), count, &params);
#ifndef NDEBUG
    // As hexspeech.cpp's line: the engine and outcome only, never audio or words.
    const auto ms = std::chrono::duration_cast<std::chrono::milliseconds>(std::chrono::steady_clock::now() - started).count();
    __android_log_print(ANDROID_LOG_DEBUG, "HexSpeech", "english %s in %lld ms, %d samples, %d terms",
                        status == TRANSCRIBE_OK ? "complete" : status == TRANSCRIBE_ERR_ABORTED ? "abandoned" : "failed",
                        static_cast<long long>(ms), count, static_cast<int>(words.size()));
#endif
    if (status != TRANSCRIBE_OK) return nullptr;
    const char *text = transcribe_full_text(session);
    if (!text) return nullptr;
    // The text on the first line, then one "start\tend\tword" line (milliseconds) per word.
    std::string bytes(text);
    for (char &ch : bytes) if (ch == '\n') ch = ' ';
    const int n_words = transcribe_n_words(session);
    for (int i = 0; i < n_words; ++i) {
        transcribe_word word;
        transcribe_word_init(&word);
        if (transcribe_get_word(session, i, &word) != TRANSCRIBE_OK || !word.text) continue;
        bytes += '\n' + std::to_string(word.t0_ms) + '\t' + std::to_string(word.t1_ms) + '\t' + word.text;
    }
    // JNI's modified UTF-8 is not standard UTF-8 (notably for supplementary code points).
    auto result = env->NewByteArray(static_cast<jsize>(bytes.size()));
    if (result) env->SetByteArrayRegion(result, 0, static_cast<jsize>(bytes.size()), reinterpret_cast<const jbyte *>(bytes.data()));
    return result;
    } catch (...) {
        return nullptr;
    }
}

// Streaming: the same transcribe.cpp session, fed in small PCM chunks while the microphone is open.
// transcribe_stream_* copies the params and vocabulary before begin returns, so the extension structs
// and term storage below are local to that call.
static std::atomic<jlong> streamAbandoned{0};
static std::atomic<jlong> streamJob{0};

static jbyteArray streamText(JNIEnv *env, transcribe_session *session) {
    transcribe_stream_text text;
    transcribe_stream_text_init(&text);
    if (transcribe_stream_get_text(session, &text) != TRANSCRIBE_OK) return nullptr;
    std::string bytes(text.committed_text ? text.committed_text : "");
    bytes += '\x1f';
    if (text.tentative_text) bytes.append(text.tentative_text, text.tentative_text_bytes);
    auto result = env->NewByteArray(static_cast<jsize>(bytes.size()));
    if (result) env->SetByteArrayRegion(result, 0, static_cast<jsize>(bytes.size()),
                                        reinterpret_cast<const jbyte *>(bytes.data()));
    return result;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_prxshetty_plume_speech_Parakeet_streamBegin(JNIEnv *env, jobject, jlong handle, jint kind, jint latency,
                                              jobjectArray vocabulary, jlong job) {
    try {
        auto session = reinterpret_cast<transcribe_session *>(handle);
        if (!session) return JNI_FALSE;
        transcribe_run_params run;
        transcribe_run_params_init(&run);
        std::vector<std::string> terms;
        const jsize n = vocabulary ? env->GetArrayLength(vocabulary) : 0;
        for (jsize i = 0; i < n; ++i) {
            auto term = static_cast<jstring>(env->GetObjectArrayElement(vocabulary, i));
            if (!term) continue;
            const char *chars = env->GetStringUTFChars(term, nullptr);
            if (chars) { terms.emplace_back(chars); env->ReleaseStringUTFChars(term, chars); }
            env->DeleteLocalRef(term);
            if (env->ExceptionCheck()) return JNI_FALSE;
        }
        std::vector<const char *> words;
        for (const auto &term : terms) words.push_back(term.c_str());
        run.vocabulary = words.empty() ? nullptr : words.data();
        run.n_vocabulary = static_cast<int32_t>(words.size());

        transcribe_stream_params stream;
        transcribe_stream_params_init(&stream);
        stream.commit_policy = TRANSCRIBE_STREAM_COMMIT_STABLE_PREFIX;
        stream.stable_prefix_agreement_n = 3;
        transcribe_parakeet_stream_ext cache;
        transcribe_parakeet_buffered_stream_ext buffered;
        if (kind == 1) {
            transcribe_parakeet_stream_ext_init(&cache);
            static const int rights[] = {1, 6, 13};
            cache.att_context_right = rights[std::clamp<int>(latency, 0, 2)];
            stream.family = &cache.ext;
        } else if (kind == 2) {
            transcribe_parakeet_buffered_stream_ext_init(&buffered);
            static const int chunks[] = {1, 2, 7};
            const int c = chunks[std::clamp<int>(latency, 0, 2)];
            buffered.left_ms = -1;
            buffered.chunk_ms = c * 80;
            buffered.right_ms = c * 80;
            stream.family = &buffered.ext;
        }
        streamJob = job;
        streamAbandoned.store(0);
        transcribe_set_abort_callback(session, [](void *) {
            return streamAbandoned.load() == streamJob;
        }, nullptr);
        const auto status = transcribe_stream_begin(session, &run, &stream);
        return status == TRANSCRIBE_OK ? JNI_TRUE : JNI_FALSE;
    } catch (...) {
        return JNI_FALSE;
    }
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_prxshetty_plume_speech_Parakeet_streamFeed(JNIEnv *env, jobject, jlong handle, jshortArray samples, jint count) {
    try {
        auto session = reinterpret_cast<transcribe_session *>(handle);
        if (!session || !samples || count < 1 || count > env->GetArrayLength(samples)) return nullptr;
        std::vector<float> pcm(count);
        jshort page[2048];
        for (int i = 0; i < count; i += 2048) {
            const int n = std::min(2048, count - i);
            env->GetShortArrayRegion(samples, i, n, page);
            if (env->ExceptionCheck()) return nullptr;
            for (int j = 0; j < n; ++j) pcm[i + j] = page[j] / 32768.0f;
        }
        if (transcribe_stream_feed(session, pcm.data(), count, nullptr) != TRANSCRIBE_OK) return nullptr;
        return streamText(env, session);
    } catch (...) {
        return nullptr;
    }
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_prxshetty_plume_speech_Parakeet_streamFinalize(JNIEnv *env, jobject, jlong handle) {
    try {
        auto session = reinterpret_cast<transcribe_session *>(handle);
        if (!session) return nullptr;
        if (transcribe_stream_finalize(session, nullptr) != TRANSCRIBE_OK) return nullptr;
        auto bytes = streamText(env, session);
        transcribe_set_abort_callback(session, nullptr, nullptr);
        return bytes;
    } catch (...) {
        return nullptr;
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_prxshetty_plume_speech_Parakeet_streamAbort(JNIEnv *, jobject, jlong handle, jlong job) {
    streamAbandoned.store(job);
    auto session = reinterpret_cast<transcribe_session *>(handle);
    if (!session) return;
    transcribe_set_abort_callback(session, nullptr, nullptr);
    transcribe_stream_reset(session);
}
