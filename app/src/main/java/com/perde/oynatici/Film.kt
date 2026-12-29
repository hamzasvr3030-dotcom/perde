@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
package com.perde.oynatici

import android.content.Intent
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ============================ Kadraj 4: ortak ============================
@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
object Yazi4 {
    private fun a(w: Int) = Font(R.font.archivo, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
    private fun b(w: Int) = Font(R.font.bigshoulders, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
    val Govde = FontFamily(a(400), a(500), a(600), a(700), a(800))
    val Baslik = FontFamily(b(300), b(600), b(700), b(800), b(900))
}
val Bobin = Color(0xFF0A0706); val Fildisi = Color(0xFFEDE7DC); val Kiremit = Color(0xFFE2572B); val Petrol = Color(0xFF2F7F86); val Deniz = Color(0xFF2F9FA8)

@Composable fun Cizim(w: Float, h: Float, modifier: Modifier = Modifier, ciz: DrawScope.() -> Unit) = Canvas(modifier.aspectRatio(w / h)) { val k = size.width / w; scale(k, k, Offset.Zero) { ciz() } }
@Composable fun dongu(ms: Int, geri: Boolean = false): State<Float> { if (!Prefs.hareket) return remember { mutableFloatStateOf(if (geri) .5f else 0f) }; return rememberInfiniteTransition(label = "d").animateFloat(0f, 1f, infiniteRepeatable(tween(ms, easing = if (geri) FastOutSlowInEasing else LinearEasing), if (geri) RepeatMode.Reverse else RepeatMode.Restart), label = "d") }
fun Modifier.gir(sira: Int = 0): Modifier = composed { val a = remember { Animatable(if (Prefs.hareket) 0f else 1f) }; LaunchedEffect(Unit) { a.animateTo(1f, tween(650, sira.coerceAtMost(9) * 70, CubicBezierEasing(.2f, .8f, .2f, 1f))) }; graphicsLayer { alpha = a.value; translationY = (1 - a.value) * 22.dp.toPx() } }
@Composable fun Baslik4(t: String, modifier: Modifier = Modifier, boy: Int = 48, renk: Color = Ink, satir: Int = 1) = Text(t, modifier.semantics { heading() }, color = renk, fontFamily = Yazi4.Baslik, fontWeight = FontWeight.ExtraBold, fontSize = boy.sp, lineHeight = (boy * 1.08f).sp, maxLines = satir, overflow = TextOverflow.Ellipsis)
@Composable fun Yz(t: String, boy: Int = 16, renk: Color = Ink, kalin: Boolean = false, modifier: Modifier = Modifier, satir: Int = Int.MAX_VALUE, hiza: TextAlign? = null) = Text(t, modifier, color = renk, fontFamily = Yazi4.Govde, fontSize = boy.sp, lineHeight = (boy * 1.36f).sp, fontWeight = if (kalin) FontWeight.SemiBold else FontWeight.Normal, maxLines = satir, overflow = TextOverflow.Ellipsis, textAlign = hiza)
@Composable fun Dugme4(t: String, modifier: Modifier = Modifier, renk: Color = Accent, yazi: Color = if (renk == Accent) OnAcc else Ink, boy: Int = 52, tikla: () -> Unit) = Box(modifier.heightIn(min = boy.dp).clip(RoundedCornerShape(8.dp)).background(renk).clickable(role = Role.Button, onClick = tikla).padding(14.dp, 6.dp), contentAlignment = Alignment.Center) { Yz(t, 16, yazi, true, satir = 2, hiza = TextAlign.Center) }
@Composable fun Kare(i: ImageVector, ad: String, yuvarlak: Boolean = false, renk: Color = Surf, tikla: () -> Unit) = Box(Modifier.size(48.dp).clip(if (yuvarlak) CircleShape else RoundedCornerShape(8.dp)).background(renk).clickable(role = Role.Button, onClickLabel = ad, onClick = tikla), contentAlignment = Alignment.Center) { Icon(i, ad, tint = Ink) }

/** Film şeridinin delikleri; sürekli kayar. */
@Composable
fun Delikler(modifier: Modifier = Modifier, sure: Int = 1600) { val t = dongu(sure); Canvas(modifier.fillMaxWidth().height(14.dp)) { val a = 26.dp.toPx(); var x = -a * t.value; while (x < size.width) { drawRoundRect(Fildisi, Offset(x + 6.dp.toPx(), 1.dp.toPx()), Size(14.dp.toPx(), 11.dp.toPx()), CornerRadius(3.dp.toPx())); x += a } } }

private val AFIS = listOf(Color(0xFF2F7F86), Color(0xFFF2B632), Color(0xFF6B4BC9), Color(0xFFE2572B), Color(0xFF2747AD))
private fun DrawScope.yol(d: String, c: Color) = drawPath(PathParser().parsePathString(d).toPath(), c)
/** Küçük resim gelene kadar (ya da hiç gelmezse) görünen çizilmiş afiş. */
@Composable
fun Afis(ad: String, modifier: Modifier = Modifier) = Canvas(modifier) { val n = Math.floorMod(ad.hashCode(), 5); drawRect(AFIS[n]); val k = maxOf(size.width / 110f, size.height / 150f)
    translate((size.width - 110 * k) / 2, (size.height - 150 * k) / 2) { scale(k, k, Offset.Zero) { when (n) {
        0 -> { drawCircle(Color(0xFFF6E7C8), 30f, Offset(55f, 60f)); yol("M-60 110Q55 80 170 110V170H-60Z", Color(0xFF0F3A44)) }
        1 -> { yol("M55 20L95 170H15Z", Color(0xFF3A1B12)); drawCircle(Color(0xFFF2B632), 10f, Offset(55f, 58f)) }
        2 -> { drawRect(Color(0xFFF3D9FF), Offset(18f, 50f), Size(22f, 120f)); drawRect(Color(0xFF2A1660), Offset(46f, 26f), Size(22f, 144f)); drawRect(Color(0xFFF3D9FF), Offset(74f, 66f), Size(22f, 104f)) }
        3 -> { drawCircle(Color(0xFFFFC247), 24f, Offset(72f, 62f)); yol("M-60 130L20 76L46 104L70 84L170 140V170H-60Z", Color(0xFF7A1F3D)) }
        else -> { drawCircle(Color(0xFFFFD84A), 26f, Offset(55f, 70f), style = Stroke(7f)); repeat(8) { rotate(it * 45f, Offset(55f, 70f)) { drawLine(Color(0xFFFFD84A), Offset(55f, 30f), Offset(55f, 40f), 7f) } } } } } } }

@Composable
fun FilmKaresi(modifier: Modifier = Modifier) { val s = dongu(2500, true); Canvas(modifier) { val k = size.width / 112f; scale(k, k, Offset.Zero) { drawRoundRect(Fildisi, Offset(4f, 16f), Size(104f, 80f), CornerRadius(6f)); drawRect(Kiremit, Offset(12f, 30f), Size(88f, 52f)); drawCircle(Color(0xFFFFC247), 14f, Offset(70f, 58 - 6 * s.value)); yol("M12 82l24 -24l18 14l14 -10l32 20z", Color(0xFF7A1F3D)); for (i in 0 until 6) { drawRoundRect(Bobin, Offset(11f + i * 16, 20f), Size(9f, 6f), CornerRadius(1.5f)); drawRoundRect(Bobin, Offset(11f + i * 16, 86f), Size(9f, 6f), CornerRadius(1.5f)) } } } }

/** Oluklu plak; ortasına kapak gelir. */
@Composable
fun Plak(modifier: Modifier = Modifier, kapak: @Composable BoxScope.() -> Unit) = Box(modifier, contentAlignment = Alignment.Center) {
    Canvas(Modifier.fillMaxSize()) { val r = size.minDimension / 2; drawCircle(Bobin, r); listOf(.84f, .77f, .69f, .6f).forEach { drawCircle(Color(0xFF3A2F29), r * it, style = Stroke(r * .015f)) }; drawArc(Color(0xFF6E5C50), -90f, 48f, false, center - Offset(r * .84f, r * .84f), Size(r * 1.68f, r * 1.68f), style = Stroke(r * .037f)); drawArc(Color(0xFF6E5C50), 100f, 30f, false, center - Offset(r * .72f, r * .72f), Size(r * 1.44f, r * 1.44f), style = Stroke(r * .03f)) }
    Box(Modifier.fillMaxSize(.46f).clip(CircleShape).background(Petrol), content = { kapak() }); Box(Modifier.fillMaxSize(.055f).clip(CircleShape).background(Fildisi)) }

@Composable
fun Dalga(caliyor: Boolean, modifier: Modifier = Modifier, renk: Color = Accent) { val t = dongu(1000); Canvas(modifier.size(132.dp, 52.dp)) { val a = size.width / 11; for (i in 0 until 11) { val b = (10 + (i * 37) % 42) / 52f; val y = if (caliyor) .3f + .7f * kotlin.math.abs(kotlin.math.sin(t.value * 3.14f + i * .9f)) else .25f; val h = (size.height * b * y).coerceAtLeast(4.dp.toPx()); drawRoundRect(renk, Offset(i * a, size.height - h), Size(a * .6f, h), CornerRadius(2.dp.toPx())) } } }

object Acildi { var bitti by mutableStateOf(false) }
@Composable
fun AcilisEkrani() { val a = remember { Animatable(0f) }; val son = remember { Animatable(1f) }
    LaunchedEffect(Unit) { if (!Prefs.hareket) { Acildi.bitti = true; return@LaunchedEffect }; a.animateTo(1f, tween(1700, easing = LinearEasing)); delay(150); son.animateTo(0f, tween(260)); Acildi.bitti = true }
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = son.value }.background(Color(0xFF17120F)).clickable(remember { MutableInteractionSource() }, null) { Acildi.bitti = true }) {
        Canvas(Modifier.fillMaxSize()) { val k = size.width / 250f; val e = CubicBezierEasing(.2f, .8f, .2f, 1f).transform((a.value * 1.7f / 1.2f).coerceIn(0f, 1f)); val x = 420 * (1 - e)
            scale(k, k, Offset.Zero) { translate(top = (size.height / k - 500) * .4f) { drawRect(Bobin, Offset(-10f, 130f), Size(280f, 190f)); for (i in -1 until 27) { val d = i * 26f + (x % 26); drawRect(Fildisi, Offset(d, 140f), Size(14f, 12f)); drawRect(Fildisi, Offset(d, 298f), Size(14f, 12f)) }
                translate(left = x) { listOf(-470f to AFIS[1], -262f to AFIS[2], -54f - 156 to AFIS[0]).forEach { (q, c) -> drawRect(c, Offset(q, 162f), Size(202f, 126f)) }; drawRect(Petrol, Offset(-60f, 162f), Size(76f, 126f)); drawRect(Kiremit, Offset(24f, 162f), Size(202f, 126f)); drawCircle(Color(0xFFFFC247), 34f, Offset(150f, 218f)); yol("M24 262l50 -40l40 32l34 -20l78 36v18H24z", Color(0xFF7A1F3D)); drawRect(AFIS[2], Offset(234f, 162f), Size(60f, 126f)) } } } }
        Baslik4("Kadraj", Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 60.dp).graphicsLayer { val g = FastOutSlowInEasing.transform(((a.value * 1.7f - 1f) / .7f).coerceIn(0f, 1f)); alpha = g; translationY = (1 - g) * 40.dp.toPx() }, 92, Color(0xFFFFB31A)) } }

@Composable
fun AltCubuk(tab: Int, sec: (Int) -> Unit) = Row(Modifier.fillMaxWidth().background(if (Film) Color(0xFF241C18) else Surf).navigationBarsPadding().padding(12.dp, 8.dp)) { listOf("Film", "Müzik", "İndir", "Kitaplık").forEachIndexed { i, ad -> val s = tab == i; Row(Modifier.weight(1f).height(52.dp).clip(RoundedCornerShape(8.dp)).clickable(role = Role.Tab) { sec(i) }.semantics { selected = s }, horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) { val f = LocalDensity.current.fontScale; Yz(ad, if (f > 1.15f) (18 / f).toInt() else 16, if (s) Accent else Muted, s, satir = 1); if (i == 2 && Dl.activeCount > 0) Box(Modifier.padding(start = 6.dp).clip(CircleShape).background(Accent).padding(horizontal = 6.dp)) { Yz("${Dl.activeCount}", 13, OnAcc, true) } } } }

// ============================ Film ============================
fun kalan(v: Video): String { val d = Prefs.dur(v.key).takeIf { it > 0 } ?: v.duration; val p = Prefs.pos(v.key); return if (p <= 0 || d <= 0) listOf(fmtDur(v.duration), fmtSize(v.size)).filter { it.isNotBlank() }.joinToString(", ") else if (p >= d * .95) "İzlendi" else "${((d - p) / 60_000).coerceAtLeast(1)} dk kaldı" }

@Composable
fun FilmEkrani(vm: LibVM, go: (Route) -> Unit) {
    val ctx = LocalContext.current; var ver by remember { mutableIntStateOf(0) }; var folderSel by remember { mutableStateOf<Folder?>(null) }; var videoSel by remember { mutableStateOf<Video?>(null) }
    val sec = remember { mutableStateListOf<String>() }; var secim by remember { mutableStateOf(false) }; var hepsi by remember { mutableStateOf(false) }; var birlikte by remember { mutableStateOf(false) }; if (birlikte) BirlikteSayfasi(vm.videos) { birlikte = false }
    BackHandlerCompat(secim) { secim = false; sec.clear() }
    val folders = remember(vm.videos, ver, vm.ver) { Library.sortFolders(Library.folders(vm.videos)) }
    val izlenen = remember(vm.videos, vm.ver) { vm.videos.filter { Prefs.playedAt(it.key) > 0 && !isWatched(it) }.sortedByDescending { Prefs.playedAt(it.key) }.take(10) }
    val yeni = remember(vm.videos, vm.ver) { vm.videos.sortedByDescending { it.dateAdded } }; val favs = remember(vm.videos, vm.ver) { val f = Favs.all(); vm.videos.filter { it.key in f } }
    Box(Modifier.fillMaxSize()) {
        if (vm.videos.isEmpty()) Column(Modifier.fillMaxSize().statusBarsPadding().padding(22.dp, 12.dp)) { Baslik4("Kadraj"); Spacer(Modifier.height(20.dp)); if (vm.loading) CircularProgressIndicator(color = Accent) else { FilmKaresi(Modifier.width(220.dp).height(230.dp)); Yz("Telefonda video bulunamadı.", 19, kalin = true); Yz("Bağlantıdan indirebilir ya da Kitaplık'taki Ağ bölümünden bilgisayardan gönderebilirsin.", 17, Muted); Spacer(Modifier.height(16.dp)); Dugme4("Bağlantıdan indir") { AppState.tab = 2 } } }
        else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = if (secim) 170.dp else 24.dp)) {
            item { Row(Modifier.fillMaxWidth().statusBarsPadding().padding(22.dp, 12.dp), verticalAlignment = Alignment.CenterVertically) { Baslik4("Kadraj", Modifier.weight(1f)); Kare(Icons.Filled.Groups, "Birlikte izle") { birlikte = true }; Spacer(Modifier.width(8.dp)); Kare(Icons.Filled.Search, "Ara") { go(Route.Search) } } }
            item { val l = izlenen.ifEmpty { yeni.take(8) }; val pg = rememberPagerState { l.size }
                Column(Modifier.fillMaxWidth().background(Bobin).padding(vertical = 8.dp)) { Delikler(); Spacer(Modifier.height(12.dp))
                    HorizontalPager(pg, contentPadding = PaddingValues(horizontal = 24.dp), pageSpacing = 10.dp, pageSize = PageSize.Fill) { i -> val v = l[i]; Box(Modifier.fillMaxWidth().height(262.dp).clip(RoundedCornerShape(4.dp)).combinedClickable(onLongClick = { videoSel = v }) { openInFolder(ctx, vm, v) }) { Thumb(v.copy(duration = 0), Modifier.fillMaxSize(), showNew = false)
                        Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Bobin).padding(16.dp, 12.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f).padding(end = 12.dp)) { Yz(v.title, 19, Color(0xFFF6F0E6), true, satir = 1); Yz(kalan(v), 15, Color(0xFFD3C6B6), satir = 1) }; Box(Modifier.size(54.dp).clip(CircleShape).background(Accent), contentAlignment = Alignment.Center) { Icon(Icons.Filled.PlayArrow, "Oynat", tint = OnAcc, modifier = Modifier.size(32.dp)) } } } }
                    Spacer(Modifier.height(12.dp)); Delikler() } }
            item { LaterCard(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) }; item { LowSpaceCard(vm, go) }
            item { Row(Modifier.fillMaxWidth().padding(start = 22.dp, end = 10.dp, top = 18.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) { Baslik4("Son eklenenler", Modifier.weight(1f), 30); TextButton({ secim = !secim; sec.clear() }) { Yz(if (secim) "Bitti" else "Seç", 17, Accent, true) } } }
            items(yeni.take(if (hepsi) 60 else 9).chunked(3), key = { "s" + it[0].key }) { r -> Row(Modifier.padding(22.dp, 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) { r.forEach { v -> val s = v.key in sec; Column(Modifier.weight(1f).combinedClickable(onLongClick = { secim = true; sec.toggle(v.key) }) { if (secim) sec.toggle(v.key) else openInFolder(ctx, vm, v) }.semantics { selected = s }) { Box { Thumb(v, Modifier.fillMaxWidth().aspectRatio(110f / 150f)); if (s) Box(Modifier.matchParentSize().border(4.dp, Accent, RoundedCornerShape(4.dp)).background(Color(0x55000000)), contentAlignment = Alignment.Center) { Box(Modifier.size(40.dp).clip(CircleShape).background(Accent), contentAlignment = Alignment.Center) { Icon(Icons.Filled.Check, "Seçili", tint = OnAcc) } } }; Yz(v.title, 15, kalin = true, modifier = Modifier.padding(top = 8.dp), satir = 2) } }; repeat(3 - r.size) { Spacer(Modifier.weight(1f)) } } }
            if (yeni.size > 9) item { TextButton({ hepsi = !hepsi }, Modifier.padding(start = 12.dp)) { Yz(if (hepsi) "Daha az göster" else "Hepsini göster", 16, Accent, true) } }
            if (favs.isNotEmpty() && !secim) { item { SectionHeader("Favoriler", "Tümü") { go(Route.Favorites) } }; item { LazyRow(contentPadding = PaddingValues(horizontal = 22.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) { items(favs, key = { it.key }) { v -> Column(Modifier.width(150.dp).clickable { PlayerActivity.open(ctx, favs, favs.indexOf(v)) }) { Thumb(v, Modifier.fillMaxWidth().aspectRatio(16 / 9f)); Yz(v.title, 15, satir = 1, modifier = Modifier.padding(top = 6.dp)) } } } } }
            if (!secim) { item { Row(Modifier.fillMaxWidth().padding(start = 22.dp, end = 10.dp, top = 22.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) { Baslik4("Klasörler", Modifier.weight(1f), 30); SortButton { ver++ } } }
                items(folders.chunked(2), key = { "k" + it[0].path }) { r -> Row(Modifier.padding(22.dp, 6.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) { r.forEach { f -> Box(Modifier.weight(1f)) { FolderTile(f, { go(Route.Videos(f.path)) }, { folderSel = f }) } }; if (r.size == 1) Spacer(Modifier.weight(1f)) } } }
        }
        if (secim) VideoSecim(yeni.take(if (hepsi) 60 else 9), sec, vm, Modifier.align(Alignment.BottomCenter)) { secim = false; sec.clear() }
    }
    folderSel?.let { f -> FolderActions(f, vm, { folderSel = null }) { go(Route.Videos(f.path)) } }; videoSel?.let { v -> VideoActions(v, vm, { videoSel = null }) { openInFolder(ctx, vm, v) } }
}

/** Seçilen videolar için alt çubuk. Silinen, Kadraj'ın her yerinden kalkar ve çöp kutusunda 30 gün bekler. */
@Composable
fun VideoSecim(videos: List<Video>, sec: MutableList<String>, vm: LibVM, modifier: Modifier = Modifier, kapat: () -> Unit) { val ctx = LocalContext.current; val ks = vm.is4(); var d by remember { mutableIntStateOf(0) }; val l = { videos.filter { it.key in sec } }; val var_ = sec.isNotEmpty()
    SelBar(sec.size, videos.size, { if (sec.size == videos.size) sec.clear() else { sec.clear(); sec.addAll(videos.map { it.key }) } }, kapat, modifier) {
        SelAction(Icons.Filled.PlayArrow, "Oynat", enabled = var_) { val x = l(); kapat(); PlayerActivity.open(ctx, x, 0) }; SelAction(Icons.Filled.Favorite, "Favori", enabled = var_) { l().forEach { if (!Favs.has(it.key)) Favs.toggle(it.key) }; kapat(); vm.bump() }; SelAction(Icons.AutoMirrored.Filled.PlaylistAdd, "Listeye", enabled = var_) { d = 1 }
        SelAction(Icons.Filled.Share, "Paylaş", enabled = var_) { ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND_MULTIPLE).setType("video/*").putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(l().map { it.uri })).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Paylaş")) }; SelAction(Icons.Filled.Lock, "Gizle", enabled = var_) { d = 2 }; SelAction(Icons.Filled.Delete, "Sil", Color(0xFFFF8A6B), var_) { d = 3 } }
    if (d == 1) PlaylistPickerDialog(sec.toList()) { d = 0; kapat() }
    if (d == 2 || d == 3) { val n = sec.size; AlertDialog({ d = 0 }, title = { Baslik4(if (d == 2) "$n video gizlensin mi?" else "$n video silinsin mi?", boy = 28, satir = 2) }, text = { Yz(if (d == 2) "Yalnız şifreli Gizli klasörde görünür. Kadraj kaldırılırsa gizli videolar da silinir." else if (Prefs.useTrash) "Çöp kutusunda 30 gün bekler, oradan geri alabilirsin." else "Kalıcı olarak silinir, geri gelmez.") }, confirmButton = { TextButton({ val x = l(); val giz = d == 2; d = 0; kapat(); ks.launch { val k = withContext(Dispatchers.IO) { x.count { if (giz) Library.moveToPrivate(ctx, it.path, it.uri) else Library.delete(ctx, it) } }; toast(ctx, "$k video ${if (giz) "gizlendi" else "silindi"}"); vm.reload() } }) { Text(if (d == 2) "Gizle" else "Sil") } }, dismissButton = { TextButton({ d = 0 }) { Text("Vazgeç") } }) } }

// ============================ Kitaplık ============================
@Composable
fun KitaplikEkrani(vm: LibVM, go: (Route) -> Unit) { val ctx = LocalContext.current; val ders = remember(vm.videos) { vm.videos.filter { K3.isLesson(it.path) } }; val yer = remember(vm.ver, vm.videos) { storageUse() }; val vb = remember(vm.videos) { vm.videos.sumOf { it.size } }; val mb = remember(vm.songs) { vm.songs.sumOf { it.size } }; val cop = remember(vm.ver) { runCatching { Trash.list(ctx).size }.getOrDefault(0) }; val s = dongu(2500, true); val don = dongu(9000)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(22.dp, 12.dp, 22.dp, 28.dp)) { Row(verticalAlignment = Alignment.CenterVertically) { Baslik4("Kitaplık", Modifier.weight(1f)); Kare(Icons.Filled.Tune, "Ayarlar", true) { go(Route.Ayar4) } }; Spacer(Modifier.height(16.dp))
        val kart: @Composable RowScope.(String, String, Color, Int, () -> Unit, DrawScope.() -> Unit) -> Unit = { ad, alt, r, i, f, c -> Column(Modifier.weight(1f).gir(i).clickable(role = Role.Button, onClick = f)) { Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)).background(r)) { Cizim(166f, 132f, ciz = c) }; Yz(ad, 18, kalin = true, modifier = Modifier.padding(top = 6.dp)); Yz(alt, 15, Muted) } }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) { kart("Filmler ve diziler", "${vm.videos.size - ders.size} video", Kiremit, 0, { go(Route.SeriesR) }) { drawCircle(Color(0xFFFFC247), 28f, Offset(110f, 56 - 9 * s.value)); yol("M0 132l50 -60l34 30l30 -24l52 54z", Color(0xFF7A1F3D)) }
            kart("Ders videoları", "${ders.size} video", Color(0xFF2747AD), 1, { go(Route.Dersler) }) { val m = Offset(83f, 66f); rotate(don.value * 360, m) { drawCircle(Color(0xFFFFD84A), 28f, m, style = Stroke(7f)); repeat(4) { rotate(it * 90f, m) { drawLine(Color(0xFFFFD84A), Offset(83f, 24f), Offset(83f, 38f), 7f) } } } } }; Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) { kart("Müzik", "${vm.songs.size} parça", Petrol, 2, { AppState.tab = 1 }) { val y = 5 * s.value; drawPath(PathParser().parsePathString("M60 96V40l50 -10v54").toPath(), Color(0xFFF6E7C8), style = Stroke(7f)); drawCircle(Color(0xFFF6E7C8), 9 + y / 2, Offset(50f, 96f)); drawCircle(Color(0xFFF6E7C8), 11 - y / 2, Offset(100f, 84f)) }
            kart("Gizli klasör", "PIN ve parmak iziyle", Color(0xFF3A2F29), 3, { go(Route.Private) }) { drawRoundRect(Color(0xFFFFB31A), Offset(55f, 60f), Size(56f, 44f), CornerRadius(6f)); drawPath(PathParser().parsePathString("M66 60V46a17 17 0 0 1 34 0v14").toPath(), Color(0xFFFFB31A), style = Stroke(7f)); drawCircle(Color(0xFF3A2F29), 6f, Offset(83f, 82f)) } }; Spacer(Modifier.height(18.dp))
        Column(Modifier.fillMaxWidth().gir(4).clip(RoundedCornerShape(8.dp)).background(Surf).padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { Row { Yz("Telefonda yer", 18, kalin = true, modifier = Modifier.weight(1f)); Yz("${fmtSize(yer.second - yer.first)} boş", 16) }
            Row(Modifier.fillMaxWidth().height(22.dp).clip(RoundedCornerShape(4.dp)).background(Bobin)) { val t = yer.second.coerceAtLeast(1).toFloat(); listOf(vb / t to Kiremit, mb / t to Deniz, ((yer.first - vb - mb).coerceAtLeast(0) / t) to Color(0xFF8C7B70)).forEach { (o, c) -> if (o > .004f) Box(Modifier.weight(o).fillMaxHeight().background(c)) }; val b = (yer.second - yer.first) / t; if (b > .004f) Spacer(Modifier.weight(b)) }
            Yz("Videolar ${fmtSize(vb)}, müzik ${fmtSize(mb)}", 15, Muted); Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Dugme4("Tekrarları bul", Modifier.weight(1f)) { go(Route.DupR) }; Dugme4("Yer aç", Modifier.weight(1f), Surf2) { go(Route.CleanupR) } } }; Spacer(Modifier.height(14.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Surf)) { val st: @Composable (ImageVector, String, String, () -> Unit) -> Unit = { i, a, b, f -> Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable(role = Role.Button, onClick = f).padding(18.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) { Icon(i, null, tint = Accent); Yz(a, 17, kalin = true, modifier = Modifier.weight(1f).padding(start = 14.dp)); if (b.isNotEmpty()) Yz(b, 15, Muted); Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Muted) } }
            st(Icons.Filled.Favorite, "Favoriler", "") { go(Route.Favorites) }; st(Icons.Filled.VideoLibrary, "Listeler", "") { PlNew.music = false; go(Route.Playlists) }; st(Icons.Filled.Wifi, "Ağ, tarayıcı ve bilgisayar", "") { go(Route.Net) }; st(Icons.Filled.History, "Geçmiş", "") { go(Route.ListenHistR) }; st(Icons.Filled.BarChart, "İstatistikler", "") { go(Route.StatsR) }; st(Icons.Filled.Delete, "Çöp kutusu", if (cop > 0) "$cop" else "") { go(Route.TrashR) }; st(Icons.Filled.Settings, "Bütün ayarlar", "") { go(Route.More) } } } }

@Composable
fun DerslerEkrani(vm: LibVM, back: () -> Unit) { val ctx = LocalContext.current; val l = remember(vm.videos, vm.ver) { Library.sort(vm.videos.filter { K3.isLesson(it.path) }) }; if (l.isEmpty()) Page("Ders videoları", back) { Empty(Icons.Filled.School, "Adında ya da klasöründe \"ders\", \"kurs\", \"lecture\" gibi kelimeler geçen videolar burada toplanır.") } else VideoList(l, vm, "Ders videoları", back) { PlayerActivity.open(ctx, l, it) } }

// ============================ Müzik: plak ============================
@Composable
fun PlakKarti(vm: LibVM) { if (!Film || vm.songs.isEmpty()) return; val ctx = LocalContext.current; val caliyor = NowState.hasItem && NowState.isMusic; val s = Music.byKey(NowState.key); val a = remember { mutableFloatStateOf(0f) }; var sf by remember { mutableFloatStateOf(0f) }; var sur by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(NowState.playing) { if (!NowState.playing || !Prefs.hareket) return@LaunchedEffect; var son = 0L; while (true) withFrameNanos { t -> if (son != 0L) a.floatValue = (a.floatValue + (t - son) / 1e9f * 40f) % 360f; son = t } }
    LaunchedEffect(NowState.ver, NowState.playing) { while (true) { Engine.player?.let { p -> sf = if (p.duration > 0) p.currentPosition.toFloat() / p.duration else 0f }; delay(500) } }
    Column(Modifier.fillMaxWidth().padding(22.dp, 8.dp), horizontalAlignment = Alignment.CenterHorizontally) { Plak(Modifier.fillMaxWidth(.72f).widthIn(max = 320.dp).aspectRatio(1f).graphicsLayer { rotationZ = a.floatValue }.clip(CircleShape).clickable(onClickLabel = "Çalan ekranını aç") { if (caliyor) AppState.showNow = true else { Engine.playSongs(ctx, vm.songs, vm.songs.indices.random(), shuffle = true) } }) { if (caliyor) ArtImage(NowState.key, s?.uri, s?.path ?: NowState.key.takeIf { it.startsWith("/") }, Modifier.fillMaxSize(), CircleShape, 256) else Cizim(120f, 120f) { yol("M5 83Q60 35 115 83A60 60 0 0 1 5 83Z", Color(0xFF0F3A44)); drawCircle(Color(0xFFF6E7C8), 14f, Offset(75f, 37f)) } }
        Spacer(Modifier.height(16.dp)); Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f).padding(end = 12.dp)) { Baslik4(if (caliyor) NowState.title else "Plak hazır", boy = 36, satir = 2); Yz(if (caliyor) NowState.artist.ifEmpty { "Bilinmeyen sanatçı" } else "${vm.songs.size} şarkıdan karışık çal", 17, Muted, satir = 1) }; Dalga(NowState.playing && caliyor) }
        if (caliyor) SeekLine(sur ?: sf, Modifier.padding(top = 8.dp), active = Accent, track = Surf2, thick = 7.dp, onDrag = { sur = it }, onDone = { f -> Engine.player?.let { it.seekTo((f * it.duration.coerceAtLeast(0)).toLong()) }; sf = f; sur = null })
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(26.dp), verticalAlignment = Alignment.CenterVertically) { val y: @Composable (ImageVector, String, () -> Unit) -> Unit = { i, ad, f -> Box(Modifier.size(58.dp).clip(CircleShape).background(Surf).clickable(onClick = f), contentAlignment = Alignment.Center) { Icon(i, ad, Modifier.size(30.dp), tint = Ink) } }
            y(Icons.Filled.SkipPrevious, "Önceki") { Engine.player?.let { if (it.currentPosition > 4000 || !it.hasPreviousMediaItem()) it.seekTo(0) else it.seekToPreviousMediaItem() } }; Box(Modifier.size(78.dp).clip(CircleShape).background(Accent).clickable { if (caliyor) Engine.player?.let { if (it.isPlaying) it.pause() else it.play() } else Engine.playSongs(ctx, vm.songs, vm.songs.indices.random(), shuffle = true) }, contentAlignment = Alignment.Center) { Icon(if (NowState.playing && caliyor) Icons.Filled.Pause else Icons.Filled.PlayArrow, "Çal", Modifier.size(42.dp), tint = OnAcc) }; y(Icons.Filled.SkipNext, "Sonraki") { Engine.player?.seekToNextMediaItem() } }
        if (caliyor) Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) { Dugme4("Sözler ve sıra", Modifier.weight(1f), Surf) { AppState.showNow = true }; Dugme4("Ekolayzer", Modifier.weight(1f), Surf) { AppState.eqSheet = true } } } }

// ============================ İndir ============================
@Composable
fun BaglantiKutusu(metin: String, yaz: (String) -> Unit, yapistir: () -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFFF6F0E6)).padding(start = 18.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) { Box(Modifier.weight(1f)) { if (metin.isEmpty()) Yz("Bağlantıyı yapıştır", 18, Color(0xFF6B5E54)); BasicTextField(metin, yaz, Modifier.fillMaxWidth().semantics { contentDescription = "Bağlantı" }, textStyle = TextStyle(Color(0xFF17120F), 18.sp, fontFamily = Yazi4.Govde), maxLines = 5, cursorBrush = SolidColor(Color(0xFF17120F))) }; Spacer(Modifier.width(10.dp)); Box(Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(6.dp)).background(Accent).clickable(role = Role.Button) { if (metin.isEmpty()) yapistir() else yaz("") }.padding(18.dp, 6.dp), contentAlignment = Alignment.Center) { Yz(if (metin.isEmpty()) "Yapıştır" else "Temizle", 17, OnAcc, true) } }
@Composable
fun IndirSeridi() { val s = dongu(2500, true); val t = dongu(1600); Cizim(390f, 150f, Modifier.fillMaxWidth()) { val e = PathEffect.dashPathEffect(floatArrayOf(14f, 12f), t.value * 26); drawLine(Fildisi, Offset(0f, 20f), Offset(390f, 20f), 10f, pathEffect = e); drawLine(Fildisi, Offset(0f, 130f), Offset(390f, 130f), 10f, pathEffect = e); translate(top = 4 - 9 * s.value) { drawPath(PathParser().parsePathString("M195 34v58M168 68l27 28l27 -28").toPath(), Color(0xFFFFB31A), style = Stroke(12f, cap = StrokeCap.Round, join = StrokeJoin.Round)) }; drawLine(Color(0xFFFFB31A), Offset(150f, 114f), Offset(240f, 114f), 10f, StrokeCap.Round) } }

// ============================ Oynatıcı: dikey panel ============================
@Composable
fun DikDenetim(a: PlayerActivity) { val ui = a.ui; Box(Modifier.fillMaxSize()) {
    Row(Modifier.align(Alignment.TopCenter).fillMaxWidth().statusBarsPadding().padding(18.dp, 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { val y: @Composable (ImageVector, String, Boolean, () -> Unit) -> Unit = { i, ad, on, f -> Box(Modifier.size(48.dp).clip(CircleShape).background(if (on) Accent else Bobin).clickable(onClick = f), contentAlignment = Alignment.Center) { Icon(i, ad, tint = if (on) OnAcc else Color(0xFFF6F0E6)) } }
        y(Icons.AutoMirrored.Filled.ArrowBack, "Geri", false) { a.closePlayer() }; Spacer(Modifier.weight(1f)); if (a.isWeb) y(Icons.Filled.Download, "İndir", true) { ui.sheet = Sheet.DOWNLOAD }; y(if (ui.fav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, "Favori", ui.fav) { a.toggleFav() }; Box(Modifier.size(48.dp).clip(CircleShape).background(Bobin), contentAlignment = Alignment.Center) { CastButton() }; y(Icons.Filled.MoreHoriz, "Diğer", false) { ui.sheet = Sheet.MORE } }
    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Bobin).clickable(remember { MutableInteractionSource() }, null) { ui.poke++ }.navigationBarsPadding().padding(bottom = 12.dp)) { Spacer(Modifier.height(8.dp)); Delikler(sure = if (ui.playing) 1600 else 60_000); Column(Modifier.padding(horizontal = 22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { Spacer(Modifier.height(2.dp)); Baslik4(ui.title, boy = if (ui.title.length > 34) 26 else 34, renk = Color(0xFFF6F0E6), satir = 2); SeekBar(a)
        if (ui.abA >= 0) Yz(if (ui.abB >= 0) "Tekrar aralığı ${fmtTime(ui.abA)} ile ${fmtTime(ui.abB)}" else "Başlangıç ${fmtTime(ui.abA)}, bitiş için tekrar dokun", 14, AccentSoft)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) { val k: @Composable (Boolean, String, () -> Unit, @Composable () -> Unit) -> Unit = { on, ad, f, ic -> Box(Modifier.size(56.dp).clip(CircleShape).background(if (on) Color(0xFF2E2520) else Color.Transparent).clickable(onClickLabel = ad, onClick = f).semantics { contentDescription = ad }, contentAlignment = Alignment.Center) { ic() } }
            k(false, "Önceki", { a.prev() }) { Icon(Icons.Filled.SkipPrevious, null, tint = Color(0xFFF6F0E6)) }; k(true, "${Prefs.seekStep} saniye geri", { a.seekBy(-Prefs.seekStep * 1000L) }) { Yz("-${Prefs.seekStep}", 17, Color(0xFFF6F0E6), true) }; Box(Modifier.size(82.dp).clip(CircleShape).background(Accent).clickable { a.togglePlay() }, contentAlignment = Alignment.Center) { Icon(if (ui.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, "Oynat/Duraklat", Modifier.size(44.dp), tint = OnAcc) }; k(true, "${Prefs.seekStep} saniye ileri", { a.seekBy(Prefs.seekStep * 1000L) }) { Yz("+${Prefs.seekStep}", 17, Color(0xFFF6F0E6), true) }; k(false, "Sonraki", { a.next() }) { Icon(Icons.Filled.SkipNext, null, tint = Color(0xFFF6F0E6).copy(alpha = if (ui.hasNext) 1f else .35f)) } }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { val z = Color(0xFF2E2520); val y = Color(0xFFF6F0E6); Dugme4("Altyazı", Modifier.weight(1f), yazi = OnAcc) { ui.sheet = Sheet.SUBS }; Dugme4("Ses", Modifier.weight(1f), z, y) { ui.sheet = Sheet.AUDIO }; Dugme4("Hız ${fmtSpeed(ui.speed)}", Modifier.weight(1f), if (ui.speed != 1f) Accent else z, if (ui.speed != 1f) OnAcc else y) { ui.sheet = Sheet.SPEED } }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { val i: @Composable (ImageVector, String, Boolean, () -> Unit) -> Unit = { ic, ad, on, f -> IconButton(f, Modifier.size(48.dp)) { Icon(ic, ad, tint = if (on) Accent else Color(0xFFCFC2B2)) } }; i(Icons.Filled.LockOpen, "Kilitle", false) { a.lock() }; i(Icons.Filled.AspectRatio, "Görüntü oranı", ui.aspect != 0) { a.cycleAspect() }; i(Icons.Filled.ScreenRotation, "Ekran yönü", false) { a.cycleOrient() }; i(Icons.Filled.MovieCreation, "Sahneyi yakala", false) { ui.sheet = Sheet.SAHNE }; i(Icons.Filled.BookmarkAdd, "Yer imi", false) { a.addBookmark() }; i(if (ui.repeat == 1) Icons.Filled.RepeatOne else Icons.Filled.Repeat, "Tekrar", ui.repeat > 0) { a.cycleRepeat() }; i(Icons.Filled.PictureInPictureAlt, "Küçük pencere", false) { a.enterPip() } } } } } }

// ============================ Ayarlar ============================
@Composable
fun AyarEkrani(vm: LibVM, go: (Route) -> Unit, back: () -> Unit) { val ctx = LocalContext.current; var ver by remember { mutableIntStateOf(0) }; val cop = remember(vm.ver) { runCatching { Trash.list(ctx).size }.getOrDefault(0) }
    val an: @Composable (String, String, Boolean, Int, (Boolean) -> Unit) -> Unit = { ad, alt, ac, i, f -> val x by animateDpAsState(if (ac) 24.dp else 0.dp, if (Prefs.hareket) tween(200) else snap(), label = "a"); Row(Modifier.fillMaxWidth().gir(i).heightIn(min = 72.dp).clip(RoundedCornerShape(20.dp)).background(Surf).toggleable(ac, role = Role.Switch) { f(it); ver++ }.padding(18.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Yz(ad, 18, kalin = true); Yz(alt, 15, Muted) }; Spacer(Modifier.width(14.dp)); Box(Modifier.size(56.dp, 32.dp).clip(CircleShape).background(if (ac) Color(0xFFC97F00) else Color(0xFF7D8790)).padding(4.dp)) { Box(Modifier.offset(x = x).size(24.dp).clip(CircleShape).background(Color.White)) } } }
    val st: @Composable (String, String, Int, String, () -> Unit) -> Unit = { ad, alt, i, sag, f -> Row(Modifier.fillMaxWidth().gir(i).heightIn(min = 72.dp).clip(RoundedCornerShape(20.dp)).background(Surf).clickable(role = Role.Button, onClick = f).padding(18.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Yz(ad, 18, kalin = true); Yz(alt, 15, Muted) }; Spacer(Modifier.width(10.dp)); if (sag.isNotEmpty()) Yz(sag, 17, kalin = true); Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Ink) } }
    BackHandlerCompat(true, back); Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(20.dp, 12.dp, 20.dp, 28.dp)) { Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Baslik4("Ayarlar", boy = 42); Yz("Kadraj ${Updater.current(ctx)}", 18, Muted) }; FilmKaresi(Modifier.size(104.dp)) }; Spacer(Modifier.height(14.dp)); key(ver) { }; Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { @Suppress("UNUSED_EXPRESSION") ver
        an("Otomatik altyazı", "Videonun yanındaki altyazı dosyası açılır", Prefs.autoSub, 0) { Prefs.autoSub = it }; an("Arka planda çal", "Ekran kapanınca sürer", Prefs.bgPlay, 1) { Prefs.bgPlay = it }; an("Küçük pencere", "Ana ekrana çıkınca video sürer", Prefs.autoPip, 2) { Prefs.autoPip = it }; an("Mobil veriyle indir", "Kapalıyken yalnız wifi", !DlPrefs.wifiOnly, 3) { DlPrefs.wifiOnly = !it }; an("Silinenler çöpe gitsin", "30 gün bekler", Prefs.useTrash, 4) { Prefs.useTrash = it }; an("Hareketli arayüz", "Kapatınca ekran sabit kalır", Prefs.hareket, 5) { Prefs.hareket = it }
        st("Çöp kutusu", "Seç, geri al ya da kalıcı sil", 6, if (cop > 0) "$cop" else "") { go(Route.TrashR) }; st("Tema", "Görünüm ve uygulama simgesi", 7, ThemeState.style.name) { go(Route.SettingsPage(3)) }; st("Bütün ayarlar", "Oynatıcı, müzik, altyazı, Köprü, indirme", 8, "") { go(Route.More) } } } }
