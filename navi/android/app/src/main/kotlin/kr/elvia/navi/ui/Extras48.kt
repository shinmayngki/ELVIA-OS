package kr.elvia.navi.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 0.2.48 더 빠른 길 비교: 지금 길과 새 길을 나란히 보여 주고 고르게 함. 대답이 없으면 지금 길 그대로 */
@Composable
fun FasterCard(o: FasterOffer, t: Palette, a: NaviActions, m: Modifier) {
    Column(m.card(t, RoundedCornerShape(20.dp), solid = true).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column {
            Text("${o.gainMin}분 빠른 길이 있어요", color = t.tx, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
            if (o.by.isNotBlank()) Text(o.by, color = t.sb, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            @Composable fun Side(head: String, time: String, detail: String, on: Boolean) = Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(if (on) t.a.copy(alpha = 0.14f) else t.ch)
                .border(if (on) 2.dp else 1.dp, if (on) t.a else t.sb.copy(alpha = 0.35f), RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 10.dp)) {
                Text(head, color = if (on) t.at else t.sb, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text(time, color = t.tx, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                Text(detail, color = t.sb, fontSize = 15.sp, maxLines = 2)
            }
            Side("지금 길", o.nowTime, o.nowDetail, false); Side("새 길", o.newTime, o.newDetail, true)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.weight(1f).height(56.dp).clip(RoundedCornerShape(14.dp)).background(t.ch).clickable { a.fasterAnswer(false) }, contentAlignment = Alignment.Center) { Text("그대로 (${o.left})", color = t.tx, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
            Box(Modifier.weight(1f).height(56.dp).clip(RoundedCornerShape(14.dp)).background(t.at).clickable { a.fasterAnswer(true) }, contentAlignment = Alignment.Center) { Text("새 길로", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold) }
        }
    }
}

/** 0.2.48 고속도로에서 앞으로 나올 곳 (가까운 순 네 곳) */
@Composable
fun RoadStopsCard(st: NaviState, t: Palette, a: NaviActions, rows: Int, m: Modifier) {
    Column(m.card(t, RoundedCornerShape(20.dp)).padding(horizontal = 12.dp, vertical = 10.dp)) {
        st.stops.take(rows).forEachIndexed { i, s ->
            if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(t.ln))
            Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
                val (w, c) = when (s.kind) { "services" -> "휴게" to Color(0xFF1F8A5B); "shelter" -> "쉼터" to Color(0xFF3E7CB1); "toll" -> "요금" to Color(0xFF7A5BC7); "jc" -> "분기" to Color(0xFFB26A1F); else -> "IC" to Color(0xFF3A6FD8) }
                Box(Modifier.width(44.dp).clip(RoundedCornerShape(8.dp)).background(c).padding(vertical = 4.dp), contentAlignment = Alignment.Center) { Text(w, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1) }
                Spacer(Modifier.width(8.dp))
                Text(s.name + if (s.exit) " →" else "", color = if (s.exit) t.at else t.tx, fontSize = 16.sp, fontWeight = if (s.exit) FontWeight.ExtraBold else FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(6.dp))
                Text(s.dist, color = t.sb, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, textAlign = TextAlign.End)
            }
        }
        if (st.hasIts) Box(Modifier.fillMaxWidth().padding(top = 6.dp).height(44.dp).clip(RoundedCornerShape(12.dp)).background(t.ch).clickable { a.cctv(1) }, contentAlignment = Alignment.Center) {
            Text("앞쪽 도로 CCTV 보기", color = t.at, fontSize = 16.sp, fontWeight = FontWeight.Bold) }
    }
}

/** 0.2.48 도로 CCTV. 소리는 내지 않음 */
@Composable
fun CctvCard(v: CctvView, t: Palette, a: NaviActions, m: Modifier) {
    var note by remember(v.url) { mutableStateOf(if (v.url.isBlank()) v.msg else "영상을 불러오는 중…") }
    Column(m.card(t, RoundedCornerShape(20.dp), solid = true).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text(v.name, color = t.tx, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis); if (v.dist.isNotBlank()) Text("${v.dist} 앞", color = t.sb, fontSize = 15.sp) }
            Box(Modifier.size(46.dp).clip(CircleShape).background(t.ch).clickable { a.cctv(0) }.semantics { contentDescription = "CCTV 닫기" }, contentAlignment = Alignment.Center) { Ico(Ic.close, 22.dp, t.sb) }
        }
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 10f).clip(RoundedCornerShape(12.dp)).background(Color(0xFF101418)), contentAlignment = Alignment.Center) {
            if (v.url.isNotBlank()) key(v.url) { LiveVideo(v.url, Modifier.fillMaxSize()) { note = it } }
            if (note.isNotBlank()) Text(note, color = Color.White, fontSize = 16.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(16.dp))
        }
        if (v.count > 1) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for ((w, op) in listOf("이전" to 3, "다음" to 2)) Box(Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(12.dp)).background(t.ch).clickable { a.cctv(op) }, contentAlignment = Alignment.Center) { Text(w, color = t.tx, fontSize = 17.sp, fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
private fun LiveVideo(url: String, m: Modifier, note: (String) -> Unit) {
    val say by rememberUpdatedState(note)
    androidx.compose.ui.viewinterop.AndroidView({ ctx ->
        android.view.TextureView(ctx).apply { surfaceTextureListener = object : android.view.TextureView.SurfaceTextureListener {
            private var mp: android.media.MediaPlayer? = null; private var sf: android.view.Surface? = null
            override fun onSurfaceTextureAvailable(t: android.graphics.SurfaceTexture, w: Int, h: Int) {
                sf = android.view.Surface(t)
                runCatching { mp = android.media.MediaPlayer().apply { setSurface(sf); setVolume(0f, 0f); setDataSource(url)
                    setOnPreparedListener { say(""); runCatching { it.start() } }; setOnErrorListener { _, _, _ -> say("영상을 불러오지 못했어요"); true }; setOnCompletionListener { say("영상이 끝났어요") }; prepareAsync() } }.onFailure { say("영상을 불러오지 못했어요") }
            }
            override fun onSurfaceTextureSizeChanged(t: android.graphics.SurfaceTexture, w: Int, h: Int) {}
            override fun onSurfaceTextureDestroyed(t: android.graphics.SurfaceTexture): Boolean { runCatching { mp?.release() }; mp = null; runCatching { sf?.release() }; sf = null; return true }
            override fun onSurfaceTextureUpdated(t: android.graphics.SurfaceTexture) {}
        } }
    }, m)
}
