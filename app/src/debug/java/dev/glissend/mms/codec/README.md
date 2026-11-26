# AOSP MMS codec

The Java sources here come from `telephony/common/com/google/android/mms` in Android Open Source Project commit `1c37e9ef69ea9e3768e0c70423fc72383abc2226`. The individual files retain their copyright notices and Apache 2.0 headers. [Pinned Android source](https://android.googlesource.com/platform/frameworks/base/+/1c37e9ef69ea9e3768e0c70423fc72383abc2226/telephony/common/com/google/android/mms)

The Glissend copy changes the package, removes hidden API annotations, keeps multipart parser state per instance, and strips diagnostic output that could expose MMS details. It uses public Android SDK APIs. Android's platform service handles network transport. Provider persistence stays in Glissend's Kotlin code.

Check upstream codec patches when updating this copy. Retain parser bounds and nesting checks, and rerun the stock and Glissend carrier controls. [Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0)
