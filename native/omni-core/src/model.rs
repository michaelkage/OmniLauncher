use serde::{Deserialize, Serialize};
#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct PresetDocument {
 pub schema_version:u32, pub preset_metadata:PresetMetadata,
 #[serde(default)] pub global_styles:GlobalStyles,
 #[serde(default)] pub interaction_matrix:Vec<InteractionRule>,
 pub layout_hierarchy:LayoutNode
}
#[derive(Debug,Clone,PartialEq,Serialize,Deserialize)]
#[serde(deny_unknown_fields)]
pub struct PresetMetadata { pub id:String,pub name:String,#[serde(default="unknown")] pub author:String,#[serde(default="version")] pub version:String,#[serde(default="engine_version")] pub engine_version:String }
fn unknown()->String{"Unknown".into()} fn version()->String{"1.0.0".into()} fn engine_version()->String{"0.1.0".into()}
#[derive(Debug,Clone,PartialEq,Serialize,Deserialize)]
#[serde(deny_unknown_fields)]
pub struct GlobalStyles {#[serde(default="font_family")]pub font_family:String,#[serde(default="animation_curve")]pub animation_curve:String}
impl Default for GlobalStyles {fn default()->Self{Self{font_family:font_family(),animation_curve:animation_curve()}}}
fn font_family()->String{"system_sans".into()} fn animation_curve()->String{"standard".into()}
#[derive(Debug,Clone,PartialEq,Serialize,Deserialize)]
#[serde(deny_unknown_fields)]
pub struct InteractionRule {pub trigger:String,pub action:String,#[serde(default)]pub target:Option<String>}
#[derive(Debug,Clone,PartialEq,Serialize,Deserialize)]
#[serde(deny_unknown_fields)]
pub struct LayoutNode {#[serde(rename="type")]pub kind:String,#[serde(default="start")]pub alignment:String,#[serde(default)]pub padding:LayoutPadding,#[serde(default)]pub components:Vec<LayoutComponent>}
fn start()->String{"start".into()}
#[derive(Debug,Clone,Default,PartialEq,Serialize,Deserialize)]
#[serde(deny_unknown_fields)]
pub struct LayoutPadding {#[serde(default)]pub top:u16,#[serde(default)]pub left:u16,#[serde(default)]pub right:u16,#[serde(default)]pub bottom:u16}
#[derive(Debug,Clone,PartialEq,Serialize,Deserialize)]
#[serde(deny_unknown_fields)]
pub struct LayoutComponent {#[serde(rename="type")]pub kind:String,#[serde(default)]pub style:Option<String>,#[serde(default)]pub behavior:Option<String>,#[serde(default="yes")]pub show_labels:bool,#[serde(default="yes")]pub show_search:bool,#[serde(default)]pub max_visible_items:Option<usize>,#[serde(default="four")]pub columns:u8,#[serde(default="ten")]pub spacing:u8,#[serde(default)]pub children:Vec<LayoutComponent>,#[serde(default)]pub filter:Option<AppFilter>}
fn yes()->bool{true} fn four()->u8{4} fn ten()->u8{10}
#[derive(Debug,Clone,Default,PartialEq,Serialize,Deserialize)]
#[serde(deny_unknown_fields)]
pub struct AppFilter {#[serde(default)]pub exclude_categories:Vec<String>,#[serde(default)]pub exclude_packages:Vec<String>}
