use crate::model::PresetDocument;
#[derive(Debug,Clone,PartialEq,Eq)]
pub struct ValidationIssue {pub path:String,pub message:String}
#[derive(Debug,Clone,Copy)]
pub struct ValidationLimits {pub max_root_components:usize,pub max_children:usize,pub max_total_components:usize,pub max_depth:usize}
impl Default for ValidationLimits {fn default()->Self{Self{max_root_components:100,max_children:100,max_total_components:500,max_depth:12}}}
pub fn validate_preset(d:&PresetDocument)->Vec<ValidationIssue>{validate_with_limits(d,ValidationLimits::default())}
pub fn validate_with_limits(d:&PresetDocument,l:ValidationLimits)->Vec<ValidationIssue>{
 let mut out=Vec::new();
 if d.schema_version!=1{add(&mut out,"$.schema_version","Expected schema version 1.");}
 let m=&d.preset_metadata;
 if m.id.is_empty()||m.id.len()>64||!m.id.bytes().all(|b|b.is_ascii_alphanumeric()||matches!(b,b'.'|b'_'|b'-')){add(&mut out,"$.preset_metadata.id","Invalid preset ID.");}
 if m.name.trim().is_empty(){add(&mut out,"$.preset_metadata.name","Name cannot be blank.");}
 if d.layout_hierarchy.kind!="vertical_scroll_stack"{add(&mut out,"$.layout_hierarchy.type","Unsupported root layout type.");}
 let p=&d.layout_hierarchy.padding;
 if [p.top,p.left,p.right,p.bottom].iter().any(|v|*v>256){add(&mut out,"$.layout_hierarchy.padding","Padding must be between 0 and 256 dp.");}
 if d.layout_hierarchy.components.len()>l.max_root_components{add(&mut out,"$.layout_hierarchy.components","Too many root components.");}
 fn walk(cs:&[crate::model::LayoutComponent],path:&str,depth:usize,count:&mut usize,l:ValidationLimits,out:&mut Vec<ValidationIssue>){
  if depth>l.max_depth{add(out,path,"Component nesting exceeds maximum depth.");return;}
  for (i,c) in cs.iter().enumerate(){*count+=1;let at=format!("{path}[{i}]");if *count>l.max_total_components{add(out,&at,"Too many components.");return;}
   if !matches!(c.kind.as_str(),"clock_widget"|"app_list_container"|"list"|"grid"|"dock"|"stack"){add(out,&format!("{at}.type"),"Unknown component type.");}
   if c.max_visible_items.is_some_and(|n|!(1..=500).contains(&n)){add(out,&format!("{at}.max_visible_items"),"Must be between 1 and 500.");}
   if !(1..=8).contains(&c.columns){add(out,&format!("{at}.columns"),"Must be between 1 and 8.");}
   if c.spacing>64{add(out,&format!("{at}.spacing"),"Must be between 0 and 64 dp.");}
   if c.children.len()>l.max_children{add(out,&format!("{at}.children"),"Too many children.");}
   walk(&c.children,&format!("{at}.children"),depth+1,count,l,out);
  }
 }
 let mut count=0;walk(&d.layout_hierarchy.components,"$.layout_hierarchy.components",1,&mut count,l,&mut out);out
}
fn add(v:&mut Vec<ValidationIssue>,p:&str,m:&str){v.push(ValidationIssue{path:p.into(),message:m.into()});}
