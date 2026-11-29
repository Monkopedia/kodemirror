/*
 * Copyright 2025 Jason Monk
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
@file:Suppress("ktlint:standard:max-line-length")

package com.monkopedia.kodemirror.lang.grammar

import com.monkopedia.kodemirror.lezer.lr.LRParser
import com.monkopedia.kodemirror.lezer.lr.ParserSpec
import com.monkopedia.kodemirror.lezer.lr.SpecializerSpec

// Specializer maps
private val specAtName = mapOf(
    "@asciiLetter" to 250,
    "@asciiUpperCase" to 250,
    "@asciiLowerCase" to 250,
    "@digit" to 250,
    "@whitespace" to 250,
    "@eof" to 250,
    "@specialize" to 76,
    "@extend" to 78,
    "@top" to 98,
    "@precedence" to 102,
    "@left" to 108,
    "@right" to 110,
    "@cut" to 112,
    "@tokens" to 116,
    "@conflict" to 126,
    "@local" to 134,
    "@else" to 142,
    "@external" to 146,
    "@context" to 176,
    "@dialects" to 180,
    "@skip" to 186,
    "@detectDelim" to 194
)

private val specKeyword = mapOf(
    "tokens" to 136,
    "from" to 148,
    "prop" to 160,
    "as" to 162,
    "propSource" to 166,
    "extend" to 170,
    "specialize" to 172
)

val lezerParser: LRParser = LRParser.deserialize(
    ParserSpec(
        version = 14,
        states =
        ">fQ]QPOOOOQO'#Ca'#CaO}QPO'#C`OOQO'#Et'#EtOOQO'#Eb'#EbQ]QPOOOxQPO'#D^O!YQPO'#D`O!_QPO'#DgO!dQQO'#DpO!iQQO'#D}O!zQPO'#EVO#PQPO'#EXO#UQPO'#E[OOQO'#E`'#E`O#ZQPO'#CdO#fQPO'#CnO\$iQPO'#CoOOQO,58z,58zO#UQPO,58zO!QQPO,58zOOQO-E8`-E8`O}QPO,59xO\$pQPO'#DbOOQO,59z,59zO\$xQPO'#DiOOQO,5:R,5:RO%ZQPO,5:[O!zQPO,5:bO!zQPO,5:iO!zQPO,5:lO#UQPO,5:nOOQO'#Cg'#CgO%`QQO,5:qO%eQPO'#EZOOQO,5:s,5:sO%mQPO,5:vO&eQPO'#CeO&pQPO,59OO#^QPO,59OOOQO,59O,59OOOQO,59Y,59YO&xQPO,59YO(bQPO'#E|O(oQPO'#E|OOQO'#E|'#E|OOQO'#Cv'#CvO)nQPO'#EzO#UQPO'#C}O*[QPO'#DQOOQO'#E{'#E{O\$sQPO'#DVO!zQPO'#DYOOQO'#FO'#FOO*cQPO'#DUOOQO'#Ez'#EzO*vQPO'#EhO+ZQPO'#D[O+lQPO'#EyOOQO'#Ey'#EyOOQO,59Z,59ZO+}QPO,59ZO,SQPO'#DROOQO1G.f1G.fO#UQPO1G.fOOQO1G/d1G/dO#UQPO1G/dO!QQPO1G/dOOQO'#DX'#DXO,[QPO'#DcO,pQPO'#EiO,{QPO,59|OOQO,59|,59|O-TQPO'#DoOOQO'#FP'#FPOOQO'#Ej'#EjO-lQPO,5:TOOQO,5:T,5:TO-}QPO'#DjO.SQPO'#DlO.jQPO'#DsOOQO1G/v1G/vO.qQQO1G/|O.vQQO1G0TO/OQQO1G0WO!zQPO1G0YO/TQPO1G0]O/YQPO'#EoO/eQPO,5:uOOQO,5:u,5:uO/mQPO'#E_OOQO1G0d1G0dO/xQPO,59POOQO,5:},5:}OOQO1G.j1G.jO0^QPO1G.jOOQO-E8a-E8aO!zQPO'#EeO0fQPO1G.tOOQO1G.t1G.tOxQPO,59_O0nQPO'#CuOOQO,59`,59`OOQO,59i,59iO#UQPO,59iO0uQPO'#EgOOQO,59d,59dOOQO,59f,59fOOQO,59h,59hOOQO'#Eg'#EgO2VQPO,59pOOQO,59l,59lO2jQPO,59lOOQO,59q,59qOOQO,59t,59tOOQO,5;S,5;SOOQO-E8f-E8fO2oQPO,59vOOQO1G.u1G.uOOQO,59m,59mO,VQPO,59mOOQO7+\$Q7+\$QOOQO7+%O7+%OO#UQPO7+%OOOQO,59},59}OOQO,5;T,5;TOOQO-E8g-E8gOOQO1G/h1G/hOOQO,5:Z,5:ZOOQO-E8h-E8hOOQO1G/o1G/oO3QQPO'#DkOOQO,5:U,5:UO3]QPO'#DnOOQO,5:W,5:WOOQO'#El'#ElO3eQPO,5:_OOQO,5:_,5:_OxQPO'#DtO3lQPO7+%hO3qQPO7+%oO!zQPO7+%oO3vQPO7+%rO3{QQO7+%tOOQO7+%w7+%wOOQO,5;Z,5;ZOOQO-E8m-E8mOOQO1G0a1G0aOOQO'#Ep'#EpO4QQPO,5:yOOQO,5:y,5:yOxQPO'#CmOOQO'#Ed'#EdO4]QPO1G.kOOQO7+\$U7+\$UP&sQPO'#EcOOQO,5;P,5;POOQO-E8c-E8cOOQO7+\$`7+\$`OOQO1G.y1G.yOOQO,59a,59aO4qQPO,59aOOQO1G/T1G/TOOQO-E8e-E8eOOQO1G/W1G/WOOQO1G/X1G/XOOQO<<Hj<<HjO4yQPO'#E|O5_QPO'#EkO5mQPO,5:VOOQO,5:V,5:VO5xQPO,5:YOOQO-E8j-E8jOOQO1G/y1G/yO6TQPO,5:`O6lQPO<<ISOOQO<<IZ<<IZO6qQQO<<IZOOQO<<I^<<I^O6vQPO<<I`OOQO-E8n-E8nOOQO1G0e1G0eO6{QPO,59XOOQO-E8b-E8bO#" +
            "nQPO'#EfO7QQPO1G.{OOQO1G.{1G.{OOQO,5;V,5;VOOQO-E8i-E8iOOQO1G/q1G/qO7YQPO1G/tO7_QPO1G/tOOQO1G/z1G/zO7gQPO'#DyOOQOAN>nAN>nO7rQPOAN>uO6lQPOAN>zOOQO1G.s1G.sOOQO,5;Q,5;QOOQO-E8d-E8dOOQO7+\$g7+\$gOOQO7+%`7+%`O7wQPO7+%`O7|QPO'#DzO8_QPO'#EmO8mQPO'#EmO8{QPO,5:eOOQO,5:e,5:eO9WQPO'#D{OOQOG24aG24aOOQOG24fG24fOOQO<<Hz<<HzOOQO,5:f,5:fO9]QPO,5;XOOQO,5;X,5;XOOQO-E8k-E8kOOQO1G0P1G0PO9kQPO'#D|OOQO,5:g,5:gOOQO1G0s1G0sO9sQPO'#EnO:OQPO,5:hOOQO,5:h,5:hOOQO,5;Y,5;YOOQO-E8l-E8lOOQO1G0S1G0S",
        stateData = ":_~O#gOSPOSQOS~O!RUO!TVO![WO!eXO!kYO!zZO!|[O#P]O#T^O#iPO~OV_O`aO#l`O~O`gO~O`iO~O!fkO~O!flO!rmO!unO!woO!xoO~O#ipO~O`rO~O`aO~OUxOYuO#ipO~O#ipO#kyO~OV_O]!SOd!SOe!SOf!SOs!ROv!`Ow!`Oz!TO}!UO!P!YO#iPO#q!OO~O_!^O~P#nO_!jO#i!fO~O]!kO_!oO!T!pO!a!qO#iPO~O`!rO~O!l!xO~O_!{O#ipO~O`!|O!R#Oa!T#Oa![#Oa!e#Oa!k#Oa!z#Oa!|#Oa#P#Oa#T#Oa#e#Oa#i#Oa~O[#OOUXX#jXX~OU#QO#j#PO~O#j#TO#k#VO~O#l#XO]#pX_#pXd#pXe#pXf#pXk#pXm#pXo#pXs#pXv#pXw#pXz#pX}#pX!P#pX#i#pX#q#pXr#pX#j#pX#k#pX~OV_O^#WO`aO~P'QOV#pX~P'QOV_O]!SOd!SOe!SOf!SOs!ROv!`Ow!`Oz!TO}!UO#iPO#q!OO~Ok#^Om#_Oo#`O_#nX!P#nXr#nX#j#nX#k#nX~P(vOr#cO~P#nO_xX!PxXrxX#jxX#kxX~P(vO_#[X!P#[Xr#[X#j#[X#k#[X~P(vO!P!YO_!OXr!OX#j!OX#k!OX~O!P!YO_#mXr#mX#j#mX#k#mX~O_#jO~OV_O#l#XO~O!W#pO!X#pO!Y#pO_!VX#i!VX#j!VX~O#j#qO_#]X#i#]X~O_#sO#i!fO~OV_O]!cX_!cX!T!cX!a!cX#i!cX!i!cX~O]!kO_#vO!T!pO!a!qO#iPO~O`#wO~O`#yO~O]!kO!T!pO!a!qO!i\$OO#iPO~O_#}O~P.XO!l\$PO~O!l\$QO!s\$RO~O!l\$SO~O]\$UO~O#j\$VO_#cX#i#cX~O_\$XO#ipO~O_\$[O!RUO#iPO~O]\$^O^\$^O`\$]O#ipOUXa#jXa~OU\$`O#j#PO~O#j#TO#k\$dO~O#k\$fO~P#nOk#^Om#_Oo#`OV#ZX]#ZX_#ZXd#ZXe#ZXf#ZXs#ZXv#ZXw#ZXz#ZX}#ZX!P#ZX#i#ZX#q#ZXr#ZX#j#ZX#k#ZX~O_xa!Pxarxa#jxa#kxa~P(vOr\$jO~O!P!YO_!Oar!Oa#j!Oa#k!Oa~O]\$nO_\$pO#iPO~O]\$qO#iPO~O_\$sO~P.XO]\$uO~O]\$vO~O]\$xO~O!l\$yO~O_\${O!RUO#iPO~O]\$^O^\$^O`\$]O#ipOUXi#jXi~O#j%OO#k%QO~O^#WO#l#XO]#pX_#pX#i#pX#j#pX~O#j%RO]#_X_#_X#i#_X~O]\$nO_%TO#iPO~O]%UO#iPO#j%VO~OV_O]!ha_!ha!T!ha!a!ha!i!ha#i!ha~O`%XO~O!l%ZO~O]%[O~O_%]O~O#j%OO#k%`O~O_%aO~O]%bO#iPO~O_%gO!a%hO#iPO~O]%iO~O_%kO~OV_O_!nX!a!nX#i!nX#j!nX~O#j%mO_#aX!a#aX#i#aX~O#j%nO_#aX!a#aX#i#aX~O_%pO!a%hO#iPO~O`%qO~O#j%sO_#aa!a#aa#i#aa~O_%vO#iPO~O#j%wO_#bX#i#bX~O_%yO#iPO~Oe#gfz#i#t~",
        goto = "/O#tPPPP#u\$TPP%S%sP%yPPPPP&r&v'SPPP'u(W(i(tP(tP(tP(t(tPP(t(tPP)O)VP)a)VP)hP)nP)vP)z)}PPP)vP*R*U*[*UP*_*U)vPP*b*eP)vPP*i*o*s*w)vPP)vP)vPP)vP)vP*z)vP)v*})vP+Q+W+^+d+j+p+w,U,[,b,h,n,t,z-QPPP-WPPPP-[-h-q-}P.j.vSROTW!li!n!r#|T\$Y!|\$Z`QOTi!n!r!|#|\$ZQfU`{a!P!R!W!Y#X#b%OQ\$e#W^\$m#w#y\$o\$q%V%q%uQ\$t\$OQ\$|\$]T%c%X%fQdQ`!Qa!P!R!W!Y#X#b%OQ!efQ#[{Q#l!`Q#t!kQ%W\$tR%l%cQv_R#RwQqZSu_wQz`Q!tlQ!umQ!vnS!yr!zQ#f!UQ\$T!wS\$^#O\$_Q\$b#TR\$w\$RT\$^#O\$_QcQQ!bdQ!dfR#o!eQbQQt]S!acdQ!cfQ!woS#Z{!QQ#m!bS#n!d!eQ\$h#[R\$l#oo|a!P!R!W!Y#X#b#w#y\$o\$q%O%V%q%uo}a!P!R!W!Y#X#b#w#y\$o\$q%O%V%q%uU#Y{|\$mQ#k!`R\$k#la!Sa!P!R!W!Y#X#b%OZ!Xa!R!Y#X%Oa!Va!P!R!W!Y#X#b%OS!gg!iR#e!TX!]a!R#X%OSROTT\$Y!|\$ZTROTRhVT!hg!iRjWX!li!n!r#|R#x!pR#z!qR!skT#{!r#|Q%Y\$uR%j%[T%d%X%fT%e%X%fR%r%hRs[R!}tQTOReTQw_R#SwQ\$_#OR\$}\$_Q#UzR\$c#UQ%P\$gR%_%PS#b!P!WR\$i#bW!Za!R#X%OS#h!Z#iR#i![Q!igR#r!iQ!niR#u!nQ\$o#wR%S\$oQ#|!rR\$r#|Q%f%XR%o%fQ%u%qR%x%uQ!zrR\$W!zQ\$Z!|R\$z\$ZTSOTQ!_aQ#d!RQ\$g#XR%^%OW![a!R#X%OR#g!YY!Pa!R!Y#X%OV#]!P!W#b`!Sa!P!R!W!Y#X#b%OS\$n#w\$oQ\$q#yQ%U\$qQ%b%VT%t%q%uY!Wa!R!Y#X%OV#a!P!W#bS!mi!nT#{!r#|",
        nodeNames = "\u26A0 LineComment BlockComment Grammar RuleDeclaration RuleName ] [ Props Prop AtName Name = Literal . } { PropEsc ParamList Body CharSet AnyChar InvertedCharSet ScopedName Call ArgList CharClass ? Optional * Repeat + Repeat1 InlineRule ) ( ParenExpression Specialization @specialize @extend Sequence PrecedenceMarker ! PrecedenceName AmbiguityMarker ~ Choice | RuleDeclaration @top PrecedenceDeclaration @precedence PrecedenceBody Precedence @left @right @cut TokensDeclaration @tokens TokensBody TokenPrecedenceDeclaration PrecedenceBody TokenConflictDeclaration @conflict ConflictBody LiteralTokenDeclaration LocalTokensDeclaration @local tokens TokensBody ElseToken @else ExternalTokensDeclaration @external from TokensBody Token ExternalConflictDeclaration ConflictBody ExternalPropDeclaration prop as ExternalPropSourceDeclaration propSource ExternalSpecializeDeclaration extend specialize ContextDeclaration @context DialectsDeclaration @dialects DialectBody TopSkipDeclaration @skip SkipScope SkipBody DetectDelimDeclaration @detectDelim",
        maxTerm = 128,
        nodeProps = listOf(
            listOf(
                "group",
                4, "Declaration Declaration",
                -16, 5, 13, 20, 21, 22, 23, 24, 26, 28, 30, 32, 33, 36, 37,
                40, 46, "Expression",
                -16, 48, 50, 57, 60, 62, 65, 66, 72, 79, 82, 84, 87, 89, 92,
                94, 96, "Declaration"
            ),
            listOf("openedBy", 6, "[", 15, "{", 34, "("),
            listOf("closedBy", 7, "]", 16, "}", 35, ")")
        ),
        propSources = listOf(lezerHighlighting),
        skippedNodes = listOf(0, 1, 2),
        repeatNodeCount = 15,
        tokenData = "3w~R!OX^\$Rpq\$Rqr\$vrs&ftu(^wx)zxy+myz+rz{+w{|+||},R}!O,W!O!P,}!P!Q-S!Q![,W!^!_.{!_!`/Q!`!a/V!a!b/[!b!c/a!c!},W!}#O0q#P#Q0v#R#S0{#T#o,W#o#p1n#p#q1s#q#r1x#r#s1}#y#z\$R\$f\$g\$R\$g#BY,W#BY#BZ2S#BZ\$IS,W\$IS\$I_2S\$I_\$I|,W\$I|\$JO2S\$JO\$JT,W\$JT\$JU2S\$JU\$KV,W\$KV\$KW2S\$KW&FU,W&FU&FV2S&FV;'S,W;'S;=`,w<%lO,W~\$WY#g~X^\$Rpq\$R#y#z\$R\$f\$g\$R#BY#BZ\$R\$IS\$I_\$R\$I|\$JO\$R\$JT\$JU\$R\$KV\$KW\$R&FU&FV\$R~\${Pz~!}#O%O~%RUO#O%O#O#P%e#P#Q&Z#Q;'S%O;'S;=`&`<%lO%O~%hRO;'S%O;'S;=`%q;=`O%O~%tVO#O%O#O#P%e#P#Q&Z#Q;'S%O;'S;=`&`;=`<%l%O<%lO%O~&`Of~~&cP;=`<%l%O~&kW]~OY&fZr&frs'Ts#O&f#O#P'Y#P;'S&f;'S;=`(W<%lO&f~'YO]~~']RO;'S&f;'S;=`'f;=`O&f~'kX]~OY&fZr&frs'Ts#O&f#O#P'Y#P;'S&f;'S;=`(W;=`<%l&f<%lO&f~(ZP;=`<%l&f~(aP!}#O(d~(gUO#O(d#O#P(y#P#Q)o#Q;'S(d;'S;=`)t<%lO(d~(|RO;'S(d;'S;=`)V;=`O(d~)YVO#O(d#O#P(y#P#Q)o#Q;'S(d;'S;=`)t;=`<%l(d<%lO(d~)tOd~~)wP;=`<%l(d~*PW]~OY)zZw)zwx'Tx#O)z#O#P*i#P;'S)z;'S;=`+g<%lO)z~*lRO;'S)z;'S;=`*u;=`O)z~*zX]~OY)zZw)zwx'Tx#O)z#O#P*i#P;'S)z;'S;=`+g;=`<%l)z<%lO)z~+jP;=`<%l)z~+rOs~~+wOr~~+|Om~~,ROo~~,WO#j~R,_W#iP#tQ}!O,W!Q![,W!c!},W#R#S,W#T#o,W\$g;'S,W;'S;=`,w<%lO,WR,zP;=`<%l,W~-SO^~~-VQz{-]!P!Q.d~-`TOz-]z{-o{;'S-];'S;=`.^<%lO-]~-rVOz-]z{-o{!P-]!P!Q.X!Q;'S-];'S;=`.^<%lO-]~.^OQ~~.aP;=`<%l-]~.iSP~OY.dZ;'S.d;'S;=`.u<%lO.d~.xP;=`<%l.d~/QO#l~~/VO[~~/[O#k~~/aOk~~/dW}!O/|!Q![/|!c!}/|#R#S/|#T#o/|\$g;'S/|;'S;=`0k<%lO/|~0RWY~}!O/|!Q![/|!c!}/|#R#S/|#T#o/|\$g;'S/|;'S;=`0k<%lO/|~0nP;=`<%l/|~0vOV~~0{OU~R1UWeP#iP#tQ}!O,W!Q![,W!c!},W#R#S,W#T#o,W\$g;'S,W;'S;=`,w<%lO,W~1sO`~~1xO!P~~1}O_~~2SO}~~2]h#g~#iP#tQX^\$Rpq\$R}!O,W!Q![,W!c!},W#R#S,W#T#o,W#y#z\$R\$f\$g\$R\$g#BY,W#BY#BZ2S#BZ\$IS,W\$IS\$I_2S\$I_\$I|,W\$I|\$JO2S\$JO\$JT,W\$JT\$JU2S\$JU\$KV,W\$KV\$KW2S\$KW&FU,W&FU&FV2S&FV;'S,W;'S;=`,w<%lO,W",
        tokenizers = listOf(0, 1),
        topRules = mapOf("Grammar" to listOf(0, 3)),
        specialized = listOf(
            SpecializerSpec(
                term = 10,
                get = { value, _ -> specAtName[value] ?: -1 }
            ),
            SpecializerSpec(
                term = 128,
                get = { value, _ -> specKeyword[value] ?: -1 }
            )
        ),
        tokenPrec = 1158
    )
)
