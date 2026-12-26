use crate::model::LayoutComponent;
use thiserror::Error;
#[derive(Debug,Error,PartialEq,Eq)]
pub enum LayoutError{#[error("component index out of bounds")]OutOfBounds,#[error("component is not a stack")]NotStack}
pub fn move_component(items:&[LayoutComponent],index:usize,offset:isize)->Vec<LayoutComponent>{
 let Some(dest)=index.checked_add_signed(offset).filter(|d|*d<items.len())else{return items.to_vec();};
 if index>=items.len()||dest==index{return items.to_vec();}let mut v=items.to_vec();let item=v.remove(index);v.insert(dest,item);v
}
pub fn remove_component(items:&[LayoutComponent],index:usize)->Vec<LayoutComponent>{if index>=items.len(){return items.to_vec();}let mut v=items.to_vec();v.remove(index);v}
pub fn append_component(items:&[LayoutComponent],component:LayoutComponent)->Vec<LayoutComponent>{let mut v=items.to_vec();v.push(component);v}
pub fn components_at_path<'a>(mut items:&'a[LayoutComponent],path:&[usize])->Result<&'a[LayoutComponent],LayoutError>{
 for &i in path{let c=items.get(i).ok_or(LayoutError::OutOfBounds)?;if c.kind!="stack"{return Err(LayoutError::NotStack);}items=&c.children;}Ok(items)
}
pub fn update_at_path<F>(items:&[LayoutComponent],path:&[usize],f:&F)->Result<Vec<LayoutComponent>,LayoutError>where F:Fn(&[LayoutComponent])->Vec<LayoutComponent>{
 let Some((&i,rest))=path.split_first()else{return Ok(f(items));};let c=items.get(i).ok_or(LayoutError::OutOfBounds)?;if c.kind!="stack"{return Err(LayoutError::NotStack);}
 let mut v=items.to_vec();let mut replacement=c.clone();replacement.children=update_at_path(&c.children,rest,f)?;v[i]=replacement;Ok(v)
}
