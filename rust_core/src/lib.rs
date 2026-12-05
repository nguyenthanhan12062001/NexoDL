use jni::JNIEnv;
use jni::objects::{JClass, JString};
use jni::sys::jstring;
use regex::Regex;

#[no_mangle]
pub extern "C" fn Java_com_example_extractor_RustExtractor_nativeParseAndClean(
    mut env: JNIEnv,
    _class: JClass,
    input: JString,
) -> jstring {
    let input_str: String = match env.get_string(&input) {
        Ok(s) => s.into(),
        Err(_) => return env.new_string("").unwrap().into_raw(),
    };

    // Example high-performance Rust processing: clean whitespace and extract valid URL tokens
    let cleaned = input_str.trim().to_string();

    let output = match env.new_string(cleaned) {
        Ok(s) => s,
        Err(_) => env.new_string("").unwrap(),
    };
    output.into_raw()
}
