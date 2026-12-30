//! Coarse-grained C ABI. The Kotlin JNI adapter should call this once per document.
use std::{ffi::CString,os::raw::c_char,slice};
use crate::{model::PresetDocument,validation::validate_preset};
/// # Safety
/// data must point to len readable bytes for the duration of this call.
#[no_mangle]
pub unsafe extern "C" fn omni_core_validate_preset(data:*const u8,len:usize)->*mut c_char{
 if data.is_null()||len==0{return std::ptr::null_mut();}let input=unsafe{slice::from_raw_parts(data,len)};
 let result=match serde_json::from_slice::<PresetDocument>(input){Ok(d)=>{let issues=validate_preset(&d);serde_json::json!({"valid":issues.is_empty(),"issues":issues.iter().map(|i|serde_json::json!({"path":i.path,"message":i.message})).collect::<Vec<_>>()}).to_string()},Err(e)=>serde_json::json!({"valid":false,"error":e.to_string()}).to_string()};
 CString::new(result).map_or(std::ptr::null_mut(),CString::into_raw)
}
/// # Safety
/// value must be null or a pointer returned by omni_core_validate_preset.
#[no_mangle]
pub unsafe extern "C" fn omni_core_string_free(value:*mut c_char){if !value.is_null(){drop(unsafe{CString::from_raw(value)});}}
