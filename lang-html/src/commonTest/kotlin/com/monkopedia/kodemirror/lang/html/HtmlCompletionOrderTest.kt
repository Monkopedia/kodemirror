/*
 * Copyright 2026 Jason Monk
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * Originally based on CodeMirror 6 by Marijn Haverbeke, licensed under MIT.
 * See NOTICE file for details.
 */
package com.monkopedia.kodemirror.lang.html

import com.monkopedia.kodemirror.autocomplete.CompletionContext
import com.monkopedia.kodemirror.autocomplete.CompletionSource
import com.monkopedia.kodemirror.state.DocPos
import com.monkopedia.kodemirror.state.EditorState
import com.monkopedia.kodemirror.state.EditorStateConfig
import com.monkopedia.kodemirror.state.asDoc
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * HTML completion options come in the schema's order, as `@codemirror/lang-html` 6.4.11 lists
 * them (`Object.keys` of the tag and attribute tables, extras appended), not sorted (#453).
 * Expected label lists from npm (`/home/jmonk/km-040/langcore-npm/probe453hc.mjs` / `.out`).
 */
class HtmlCompletionOrderTest {
    private fun labels(source: CompletionSource, marked: String, explicit: Boolean): String? {
        val pos = marked.indexOf('|')
        val doc = marked.removeRange(pos, pos + 1)
        val state = EditorState.create(
            EditorStateConfig(doc = doc.asDoc(), extensions = htmlLanguage.extension)
        )
        return source(CompletionContext(state, DocPos(pos), explicit))?.options?.joinToString(",") {
            it.label
        }
    }

    private fun check(source: CompletionSource, cases: List<Triple<String, Boolean, String?>>) {
        val wrong = cases.filter { (src, explicit, expected) ->
            labels(source, src, explicit) !=
                expected
        }
            .map { (src, explicit, expected) ->
                "$src\n  expected $expected\n  actual   ${labels(source, src, explicit)}"
            }
        assertEquals(emptyList(), wrong, wrong.joinToString("\n"))
    }

    private val cases = listOf(
        Triple(
            "<|",
            false,
            "a,abbr,address,area,article,aside,audio,b,base,bdi,bdo,blockquote,body,br,button,canvas,caption,center,cite,code,col,colgroup,command,data,datagrid,datalist,dd,del,details,dfn,div,dl,dt,em,embed,eventsource,fieldset,figcaption,figure,footer,form,h1,h2,h3,h4,h5,h6,head,header,hgroup,hr,html,i,iframe,img,input,ins,kbd,keygen,label,legend,li,link,map,mark,menu,meta,meter,nav,noscript,object,ol,optgroup,option,output,p,param,pre,progress,q,rp,rt,ruby,samp,script,section,select,slot,small,source,span,strong,style,sub,summary,sup,table,tbody,td,template,textarea,tfoot,th,thead,time,title,tr,track,ul,var,video,wbr"
        ),
        Triple(
            "<div |",
            false,
            "accesskey,class,contenteditable,contextmenu,dir,draggable,dropzone,hidden,id,inert,itemid,itemprop,itemref,itemscope,itemtype,lang,spellcheck,autocorrect,autocapitalize,style,tabindex,title,translate,rel,role,aria-activedescendant,aria-atomic,aria-autocomplete,aria-busy,aria-checked,aria-controls,aria-describedby,aria-disabled,aria-dropeffect,aria-expanded,aria-flowto,aria-grabbed,aria-haspopup,aria-hidden,aria-invalid,aria-label,aria-labelledby,aria-level,aria-live,aria-multiline,aria-multiselectable,aria-owns,aria-posinset,aria-pressed,aria-readonly,aria-relevant,aria-required,aria-selected,aria-setsize,aria-sort,aria-valuemax,aria-valuemin,aria-valuenow,aria-valuetext,onbeforeunload,oncopy,oncut,ondragstart,ondragover,ondragleave,ondragenter,ondragend,ondrag,onpaste,onfocus,onblur,onchange,onclick,onload,onmousedown,onmouseenter,onmouseleave,onmouseup,onkeydown,onkeyup,onresize,onscroll,onunload"
        ),
        Triple(
            "<div cl|",
            false,
            "accesskey,class,contenteditable,contextmenu,dir,draggable,dropzone,hidden,id,inert,itemid,itemprop,itemref,itemscope,itemtype,lang,spellcheck,autocorrect,autocapitalize,style,tabindex,title,translate,rel,role,aria-activedescendant,aria-atomic,aria-autocomplete,aria-busy,aria-checked,aria-controls,aria-describedby,aria-disabled,aria-dropeffect,aria-expanded,aria-flowto,aria-grabbed,aria-haspopup,aria-hidden,aria-invalid,aria-label,aria-labelledby,aria-level,aria-live,aria-multiline,aria-multiselectable,aria-owns,aria-posinset,aria-pressed,aria-readonly,aria-relevant,aria-required,aria-selected,aria-setsize,aria-sort,aria-valuemax,aria-valuemin,aria-valuenow,aria-valuetext,onbeforeunload,oncopy,oncut,ondragstart,ondragover,ondragleave,ondragenter,ondragend,ondrag,onpaste,onfocus,onblur,onchange,onclick,onload,onmousedown,onmouseenter,onmouseleave,onmouseup,onkeydown,onkeyup,onresize,onscroll,onunload"
        ),
        Triple(
            "<input |",
            false,
            "alt,dirname,form,formaction,height,list,max,maxlength,min,name,pattern,placeholder,size,src,step,value,width,accept,autocomplete,autofocus,checked,disabled,formenctype,formmethod,formnovalidate,formtarget,multiple,readonly,required,type,accesskey,class,contenteditable,contextmenu,dir,draggable,dropzone,hidden,id,inert,itemid,itemprop,itemref,itemscope,itemtype,lang,spellcheck,autocorrect,autocapitalize,style,tabindex,title,translate,rel,role,aria-activedescendant,aria-atomic,aria-autocomplete,aria-busy,aria-checked,aria-controls,aria-describedby,aria-disabled,aria-dropeffect,aria-expanded,aria-flowto,aria-grabbed,aria-haspopup,aria-hidden,aria-invalid,aria-label,aria-labelledby,aria-level,aria-live,aria-multiline,aria-multiselectable,aria-owns,aria-posinset,aria-pressed,aria-readonly,aria-relevant,aria-required,aria-selected,aria-setsize,aria-sort,aria-valuemax,aria-valuemin,aria-valuenow,aria-valuetext,onbeforeunload,oncopy,oncut,ondragstart,ondragover,ondragleave,ondragenter,ondragend,ondrag,onpaste,onfocus,onblur,onchange,onclick,onload,onmousedown,onmouseenter,onmouseleave,onmouseup,onkeydown,onkeyup,onresize,onscroll,onunload"
        ),
        Triple(
            "<a |",
            false,
            "href,ping,type,media,target,hreflang,accesskey,class,contenteditable,contextmenu,dir,draggable,dropzone,hidden,id,inert,itemid,itemprop,itemref,itemscope,itemtype,lang,spellcheck,autocorrect,autocapitalize,style,tabindex,title,translate,rel,role,aria-activedescendant,aria-atomic,aria-autocomplete,aria-busy,aria-checked,aria-controls,aria-describedby,aria-disabled,aria-dropeffect,aria-expanded,aria-flowto,aria-grabbed,aria-haspopup,aria-hidden,aria-invalid,aria-label,aria-labelledby,aria-level,aria-live,aria-multiline,aria-multiselectable,aria-owns,aria-posinset,aria-pressed,aria-readonly,aria-relevant,aria-required,aria-selected,aria-setsize,aria-sort,aria-valuemax,aria-valuemin,aria-valuenow,aria-valuetext,onbeforeunload,oncopy,oncut,ondragstart,ondragover,ondragleave,ondragenter,ondragend,ondrag,onpaste,onfocus,onblur,onchange,onclick,onload,onmousedown,onmouseenter,onmouseleave,onmouseup,onkeydown,onkeyup,onresize,onscroll,onunload"
        ),
        Triple(
            "<div>|",
            true,
            "<a,<abbr,<address,<area,<article,<aside,<audio,<b,<base,<bdi,<bdo,<blockquote,<body,<br,<button,<canvas,<caption,<center,<cite,<code,<col,<colgroup,<command,<data,<datagrid,<datalist,<dd,<del,<details,<dfn,<div,<dl,<dt,<em,<embed,<eventsource,<fieldset,<figcaption,<figure,<footer,<form,<h1,<h2,<h3,<h4,<h5,<h6,<head,<header,<hgroup,<hr,<html,<i,<iframe,<img,<input,<ins,<kbd,<keygen,<label,<legend,<li,<link,<map,<mark,<menu,<meta,<meter,<nav,<noscript,<object,<ol,<optgroup,<option,<output,<p,<param,<pre,<progress,<q,<rp,<rt,<ruby,<samp,<script,<section,<select,<slot,<small,<source,<span,<strong,<style,<sub,<summary,<sup,<table,<tbody,<td,<template,<textarea,<tfoot,<th,<thead,<time,<title,<tr,<track,<ul,<var,<video,<wbr,</div>"
        ),
        Triple("<ul>|", true, "<li,<script,<template,<ul,<ol,</ul>"),
        Triple(
            "<select><|",
            false,
            "a,abbr,address,area,article,aside,audio,b,base,bdi,bdo,blockquote,body,br,button,canvas,caption,center,cite,code,col,colgroup,command,data,datagrid,datalist,dd,del,details,dfn,div,dl,dt,em,embed,eventsource,fieldset,figcaption,figure,footer,form,h1,h2,h3,h4,h5,h6,head,header,hgroup,hr,html,i,iframe,img,input,ins,kbd,keygen,label,legend,li,link,map,mark,menu,meta,meter,nav,noscript,object,ol,optgroup,option,output,p,param,pre,progress,q,rp,rt,ruby,samp,script,section,select,slot,small,source,span,strong,style,sub,summary,sup,table,tbody,td,template,textarea,tfoot,th,thead,time,title,tr,track,ul,var,video,wbr,/select"
        ),
        Triple(
            "<html><head><|",
            false,
            "title,base,link,style,meta,script,noscript,command,/head,/html"
        ),
        Triple(
            "<input type=\"|",
            false,
            "hidden,text,search,tel,url,email,password,datetime,date,month,week,time,datetime-local,number,range,color,checkbox,radio,file,submit,image,reset,button"
        ),
        Triple("<div dir=|", false, "ltr,rtl,auto")
    )

    private val extraCases = listOf(
        Triple(
            "<|",
            false,
            "a,abbr,address,area,article,aside,audio,b,base,bdi,bdo,blockquote,body,br,button,canvas,caption,center,cite,code,col,colgroup,command,data,datagrid,datalist,dd,del,details,dfn,div,dl,dt,em,embed,eventsource,fieldset,figcaption,figure,footer,form,h1,h2,h3,h4,h5,h6,head,header,hgroup,hr,html,i,iframe,img,input,ins,kbd,keygen,label,legend,li,link,map,mark,menu,meta,meter,nav,noscript,object,ol,optgroup,option,output,p,param,pre,progress,q,rp,rt,ruby,samp,script,section,select,slot,small,source,span,strong,style,sub,summary,sup,table,tbody,td,template,textarea,tfoot,th,thead,time,title,tr,track,ul,var,video,wbr,aaa"
        ),
        Triple(
            "<div |",
            false,
            "accesskey,class,contenteditable,contextmenu,dir,draggable,dropzone,hidden,id,inert,itemid,itemprop,itemref,itemscope,itemtype,lang,spellcheck,autocorrect,autocapitalize,style,tabindex,title,translate,rel,role,aria-activedescendant,aria-atomic,aria-autocomplete,aria-busy,aria-checked,aria-controls,aria-describedby,aria-disabled,aria-dropeffect,aria-expanded,aria-flowto,aria-grabbed,aria-haspopup,aria-hidden,aria-invalid,aria-label,aria-labelledby,aria-level,aria-live,aria-multiline,aria-multiselectable,aria-owns,aria-posinset,aria-pressed,aria-readonly,aria-relevant,aria-required,aria-selected,aria-setsize,aria-sort,aria-valuemax,aria-valuemin,aria-valuenow,aria-valuetext,onbeforeunload,oncopy,oncut,ondragstart,ondragover,ondragleave,ondragenter,ondragend,ondrag,onpaste,onfocus,onblur,onchange,onclick,onload,onmousedown,onmouseenter,onmouseleave,onmouseup,onkeydown,onkeyup,onresize,onscroll,onunload,zattr"
        )
    )

    @Test
    fun optionsComeInSchemaOrder() = check(htmlCompletionSource, cases)

    @Test
    fun extraTagsAndAttributesAreAppended() = check(
        htmlCompletionSourceWith(
            HtmlCompletionConfig(
                extraTags = mapOf("aaa" to TagSpec()),
                extraGlobalAttributes = mapOf("zattr" to null, "class" to null)
            )
        ),
        extraCases
    )
}
