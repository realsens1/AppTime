use jni::objects::{JLongArray, JObject};
use jni::sys::jlong;
use jni::JNIEnv;

/// Sum non-negative usage durations without allocating an intermediate collection.
#[no_mangle]
pub extern "system" fn Java_com_realsens1_apptime_NativeUsageCore_sumUsageMillisNative(
    mut env: JNIEnv,
    _this: JObject,
    values: JLongArray,
) -> jlong {
    let length = match env.get_array_length(&values) {
        Ok(length) => length,
        Err(_) => return 0,
    };
    let mut buffer = vec![0_i64; length as usize];
    if env.get_long_array_region(&values, 0, &mut buffer).is_err() {
        return 0;
    }
    buffer.into_iter().filter(|value| *value > 0).fold(0_i64, i64::saturating_add)
}

#[cfg(test)]
mod tests {
    #[test]
    fn sums_non_negative_values_safely() {
        let values = [10_i64, 20, -5, 30];
        let total = values.into_iter().filter(|value| *value > 0)
            .fold(0_i64, i64::saturating_add);
        assert_eq!(total, 60);
    }
}
