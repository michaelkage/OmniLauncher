use serde::{Deserialize,Serialize};use thiserror::Error;
pub const MAX_THEME_BYTES:usize=64*1024;
#[derive(Debug,Clone,PartialEq,Serialize,Deserialize)]
#[serde(deny_unknown_fields)]
pub struct ThemePack{pub schema_version:u32,pub pack_metadata:ThemeMetadata,pub palettes:ThemePalettes}
#[derive(Debug,Clone,PartialEq,Serialize,Deserialize)]
#[serde(deny_unknown_fields)]
pub struct ThemeMetadata{pub id:String,pub name:String,#[serde(default="unknown")]pub author:String,#[serde(default="version")]pub version:String}
fn unknown()->String{"Unknown".into()}fn version()->String{"1.0.0".into()}
#[derive(Debug,Clone,PartialEq,Serialize,Deserialize)]
#[serde(deny_unknown_fields)]
pub struct ThemePalettes{pub light:ThemePalette,pub dark:ThemePalette}
#[derive(Debug,Clone,PartialEq,Serialize,Deserialize)]
#[serde(deny_unknown_fields)]
pub struct ThemePalette{pub primary:String,pub secondary:String,pub tertiary:String,pub background:String,pub surface:String}
#[derive(Debug,Error)]
pub enum ThemeError{#[error("theme pack exceeds 64 KiB")]TooLarge,#[error("invalid theme JSON: {0}")]Json(#[from]serde_json::Error),#[error("{0}")]Invalid(String)}
pub fn decode_theme(b:&[u8])->Result<ThemePack,ThemeError>{if b.len()>MAX_THEME_BYTES{return Err(ThemeError::TooLarge);}let p=serde_json::from_slice(b)?;validate_theme(&p)?;Ok(p)}
pub fn encode_theme(p:&ThemePack)->Result<Vec<u8>,ThemeError>{validate_theme(p)?;let b=serde_json::to_vec(p)?;if b.len()>MAX_THEME_BYTES{return Err(ThemeError::TooLarge);}Ok(b)}
pub fn validate_theme(p:&ThemePack)->Result<(),ThemeError>{
 let m=&p.pack_metadata;if p.schema_version!=1{return Err(ThemeError::Invalid("unsupported schema version".into()));}
 if m.id.is_empty()||m.id.len()>64||!m.id.bytes().all(|b|b.is_ascii_alphanumeric()||matches!(b,b'.'|b'_'|b'-')){return Err(ThemeError::Invalid("invalid theme ID".into()));}
 if m.name.trim().is_empty()||m.name.len()>64||m.author.len()>64{return Err(ThemeError::Invalid("invalid metadata length".into()));}
 let parts:Vec<_>=m.version.split('.').collect();if parts.len()!=3||parts.iter().any(|s|s.is_empty()||!s.bytes().all(|b|b.is_ascii_digit())){return Err(ThemeError::Invalid("invalid semantic version".into()));}
 for pal in [&p.palettes.light,&p.palettes.dark]{for c in [&pal.primary,&pal.secondary,&pal.tertiary,&pal.background,&pal.surface]{if c.len()!=7||!c.starts_with('#')||!c[1..].bytes().all(|b|b.is_ascii_hexdigit()){return Err(ThemeError::Invalid("palette values must be six-digit hex colours".into()));}}}Ok(())
}
