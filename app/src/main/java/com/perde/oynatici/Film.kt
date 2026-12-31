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
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.ui.draw.shadow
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.em
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ============================ Kadraj 4: ortak ============================
object Yazi4 {
    val Govde = FontFamily(Font(R.font.manrope_regular, FontWeight.Normal), Font(R.font.manrope_medium, FontWeight.Medium), Font(R.font.manrope_semibold, FontWeight.SemiBold), Font(R.font.manrope_bold, FontWeight.Bold))
    val Baslik = Govde
}
/** Koyu panel: ana ekranın tek önemli karosu, alt çubuk ve görüntünün üstündeki denetimler. */
val Bobin = Color(0xFF1E2328); val Fildisi = Color(0xFFFFFFFF); val PanelSoluk = Color(0xFFD5DADF); val Kiremit = Color(0xFFF0A094); val Gri = Color(0xFF4B8E99)

@Composable fun Cizim(w: Float, h: Float, modifier: Modifier = Modifier, ciz: DrawScope.() -> Unit) = Canvas(modifier.aspectRatio(w / h)) { val k = size.width / w; scale(k, k, Offset.Zero) { ciz() } }
@Composable fun dongu(ms: Int, geri: Boolean = false): State<Float> { if (!Prefs.hareket) return remember { mutableFloatStateOf(if (geri) .5f else 0f) }; return rememberInfiniteTransition(label = "d").animateFloat(0f, 1f, infiniteRepeatable(tween(ms, easing = if (geri) FastOutSlowInEasing else LinearEasing), if (geri) RepeatMode.Reverse else RepeatMode.Restart), label = "d") }
fun Modifier.gir(sira: Int = 0): Modifier = composed { val a = remember { Animatable(if (Prefs.hareket) 0f else 1f) }; LaunchedEffect(Unit) { a.animateTo(1f, tween(650, sira.coerceAtMost(9) * 70, CubicBezierEasing(.2f, .8f, .2f, 1f))) }; graphicsLayer { alpha = a.value; translationY = (1 - a.value) * 22.dp.toPx() } }
@Composable fun Baslik4(t: String, modifier: Modifier = Modifier, boy: Int = 48, renk: Color = Ink, satir: Int = 1) = Text(t, modifier.semantics { heading() }, color = renk, fontFamily = Yazi4.Baslik, fontWeight = FontWeight.SemiBold, fontSize = (boy * if (boy >= 60) .66f else .7f).sp, lineHeight = (boy * .92f).sp, letterSpacing = if (boy >= 44) (-.05).em else (-.03).em, maxLines = satir, overflow = TextOverflow.Ellipsis)
@Composable fun Yz(t: String, boy: Int = 16, renk: Color = Ink, kalin: Boolean = false, modifier: Modifier = Modifier, satir: Int = Int.MAX_VALUE, hiza: TextAlign? = null) = Text(t, modifier, color = renk, fontFamily = Yazi4.Govde, fontSize = boy.sp, lineHeight = (boy * 1.36f).sp, fontWeight = if (kalin) FontWeight.SemiBold else FontWeight.Normal, maxLines = satir, overflow = TextOverflow.Ellipsis, textAlign = hiza)
@Composable fun Dugme4(t: String, modifier: Modifier = Modifier, renk: Color = Accent, yazi: Color = if (renk == Accent) AnaYazi else Ink, boy: Int = 54, tikla: () -> Unit) = Box(modifier.heightIn(min = boy.dp).clip(CircleShape).background(if (renk == Accent) AnaRenk else renk).clickable(role = Role.Button, onClick = tikla).padding(18.dp, 6.dp), contentAlignment = Alignment.Center) { Yz(t, 16, yazi, true, satir = 2, hiza = TextAlign.Center) }
@Composable fun Kare(i: ImageVector, ad: String, renk: Color = Surf2, boy: Int = 48, tikla: () -> Unit) = Box(Modifier.size(boy.dp).clip(CircleShape).background(renk).clickable(role = Role.Button, onClickLabel = ad, onClick = tikla), contentAlignment = Alignment.Center) { Icon(i, ad, Modifier.size((boy * .45f).dp), tint = Ink) }

private fun DrawScope.yol(d: String, c: Color) = drawPath(PathParser().parsePathString(d).toPath(), c)
/** Işık alan yuvarlak yüzey; yalnız Kadraj'ın kendi görünümünde, öteki stillerde düz karo. */
fun Modifier.kadrajKaro(kose: Int = 28, secili: Boolean = false, golge: androidx.compose.ui.unit.Dp = 6.dp): Modifier = if (Film) cam(RoundedCornerShape(kose.dp), secili = secili, golge = golge) else clip(RoundedCornerShape(kose.dp)).background(if (secili) Surf2 else Surf)
val CamBeyaz = Color(0x24FFFFFF)
/** Birincil düğme: Kadraj'da beyaz, öteki stillerde vurgu. */
val AnaRenk: Color get() = if (Film) Color.White else Accent
val AnaYazi: Color get() = if (Film) Color.Black else OnAcc

@Composable fun Hale(i: ImageVector, boy: Int = 44, acik: Boolean = false) = Box(Modifier.size(boy.dp).clip(CircleShape).background(if (acik) AnaRenk else Surf2), contentAlignment = Alignment.Center) { Icon(i, null, Modifier.size((boy * .5f).dp), tint = if (acik) AnaYazi else Accent) }
@Composable fun Satirlik(ad: String, alt: String = "", ikon: ImageVector? = null, sag: String = "", modifier: Modifier = Modifier, tikla: () -> Unit) = Row(modifier.fillMaxWidth().clickable(role = Role.Button, onClick = tikla).heightIn(min = 62.dp).padding(18.dp, 7.dp), verticalAlignment = Alignment.CenterVertically) { if (ikon != null) Hale(ikon); Column(Modifier.weight(1f).padding(start = if (ikon != null) 14.dp else 0.dp, end = 10.dp)) { Yz(ad, 17, kalin = true, satir = 2); if (alt.isNotBlank()) Yz(alt, 15, Muted, satir = 2) }; if (sag.isNotBlank()) Yz(sag, 15, Accent, true, satir = 1); Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Muted) }
@Composable fun Halka(oran: Float, boy: Int, kalin: Int, ic: @Composable BoxScope.() -> Unit) = Box(Modifier.size(boy.dp), contentAlignment = Alignment.Center) { Canvas(Modifier.fillMaxSize()) { val w = kalin.dp.toPx(); val s = Size(size.width - w, size.height - w); drawArc(CamBeyaz, 0f, 360f, false, Offset(w / 2, w / 2), s, style = Stroke(w)); if (oran > 0) drawArc(Accent, -90f, 360 * oran.coerceIn(0f, 1f), false, Offset(w / 2, w / 2), s, style = Stroke(w, cap = StrokeCap.Round)) }; ic() }

private val SAHNE = listOf(listOf(0xFF0D141C, 0xFF2B3D4C, 0xFF7E95A0, 0xFFB9C3C4), listOf(0xFF0B1A20, 0xFF24505A, 0xFF5F97A0, 0xFFAFCFD0), listOf(0xFF12161C, 0xFF3A434E, 0xFF808C98, 0xFFC4CBD1), listOf(0xFF0A1420, 0xFF1F3A58, 0xFF5B7FA0, 0xFFA9BFD0))
/** Küçük resim gelene kadar (ya da hiç gelmezse) duran film sahnesi: ay ve tepeler, adına göre değişir. */
@Composable
fun Afis(ad: String, modifier: Modifier = Modifier) { val h = kotlin.math.abs(ad.hashCode()); Canvas(modifier) { val w = size.width; val b = size.height; drawRect(Brush.verticalGradient(SAHNE[h % 4].map { Color(it) })); val m = Offset(w * (.22f + .56f * (h / 7 % 10) / 10f), b * (.26f + .1f * (h / 11 % 4) / 4f)); val r = minOf(w, b) * .075f
    drawCircle(Brush.radialGradient(listOf(Color(0x99FFFFFF), Color(0x40EAF0F2), Color.Transparent), m, r * 5), r * 5, m); drawCircle(Color(0xFFF7FAFA), r, m); val k = (h / 13 % 10) / 10f
    fun tepe(y: Float, d: Float, c: List<Color>) = drawPath(Path().apply { moveTo(0f, b * y); cubicTo(w * (.18f + .1f * k), b * (y - d), w * .34f, b * (y - d * .6f), w * .5f, b * y); cubicTo(w * .68f, b * (y + d * .5f), w * (.8f - .08f * k), b * (y - d * .9f), w, b * (y - d * .3f)); lineTo(w, b); lineTo(0f, b); close() }, Brush.verticalGradient(c, b * (y - d), b))
    tepe(.56f, .14f, listOf(Color(0xBF5F7480), Color(0xBF2C3A44))); tepe(.69f, .1f, listOf(Color(0xFF33434E), Color(0xFF141C23))); tepe(.84f, .05f, listOf(Color(0xFF182129), Color(0xFF05080A))) } }
/** Kapağı olmayan parçanın resmi: ışıkta üç küre. */
@Composable
fun Kureler(modifier: Modifier = Modifier) = Canvas(modifier) { val k = size.minDimension / 300f; scale(k, k, Offset.Zero) { drawRect(Brush.linearGradient(listOf(Color(0xFFA9C3CC), Color(0xFF2B4450), Color(0xFF0B1216)), Offset.Zero, Offset(300f, 300f)), size = Size(300f, 300f)); drawOval(Color(0x6605090B), Offset(36f, 236f), Size(280f, 52f))
    fun kure(x: Float, y: Float, r: Float, a: Color, b: Color, c: Color) = drawCircle(Brush.radialGradient(0f to a, .4f to b, 1f to c, center = Offset(x - r * .28f, y - r * .48f), radius = r * 1.7f), r, Offset(x, y))
    kure(190f, 172f, 92f, Color(0xFF33525E), Color(0xFF17272E), Color(0xFF070C0F)); kure(112f, 130f, 62f, Color(0xFFF4FBFC), Color(0xFF8FB6C1), Color(0xFF1F3841)); kure(212f, 82f, 22f, Color(0xFFF4FBFC), Color(0xFF8FB6C1), Color(0xFF1F3841)) } }

/** Logo: ince çerçeve ve oynat üçgeni. */
@Composable
fun FilmKaresi(modifier: Modifier = Modifier) = Canvas(modifier) { val k = minOf(size.width, size.height) / 112f; scale(k, k, Offset.Zero) { drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF4A515A), Color(0xFF0C0E10)), 4f, 108f), Offset(4f, 4f), Size(104f, 104f), CornerRadius(30f)); yol("M46 38L76 56L46 74Z", Color.White) } }

/** Satırları tek yüzeyde toplar. */
@Composable fun Liste(modifier: Modifier = Modifier, ic: @Composable ColumnScope.() -> Unit) = Column(modifier.fillMaxWidth().kadrajKaro(30).padding(vertical = 6.dp), content = ic)

/** Oluklu plak; ortasına kapak gelir. */
@Composable
fun Plak(modifier: Modifier = Modifier, kapak: @Composable BoxScope.() -> Unit) = Box(modifier, contentAlignment = Alignment.Center) {
    Canvas(Modifier.fillMaxSize()) { val r = size.minDimension / 2; drawCircle(Color(0xFF1D2023), r); listOf(.84f, .77f, .69f, .6f).forEach { drawCircle(Color(0xFF24282B), r * it, style = Stroke(r * .015f)) }; drawArc(Color(0xFF3A3F43), -90f, 48f, false, center - Offset(r * .84f, r * .84f), Size(r * 1.68f, r * 1.68f), style = Stroke(r * .037f)); drawArc(Color(0xFF3A3F43), 100f, 30f, false, center - Offset(r * .72f, r * .72f), Size(r * 1.44f, r * 1.44f), style = Stroke(r * .03f)) }
    Box(Modifier.fillMaxSize(.46f).clip(CircleShape).background(Color(0xFF2C3034)), content = { kapak() }); Box(Modifier.fillMaxSize(.055f).clip(CircleShape).background(Fildisi)) }

@Composable
fun Dalga(caliyor: Boolean, modifier: Modifier = Modifier, renk: Color = Accent) { val t = dongu(1000); Canvas(modifier.size(132.dp, 52.dp)) { val a = size.width / 11; for (i in 0 until 11) { val b = (10 + (i * 37) % 42) / 52f; val y = if (caliyor) .3f + .7f * kotlin.math.abs(kotlin.math.sin(t.value * 3.14f + i * .9f)) else .25f; val h = (size.height * b * y).coerceAtLeast(4.dp.toPx()); drawRoundRect(renk, Offset(i * a, size.height - h), Size(a * .6f, h), CornerRadius(2.dp.toPx())) } } }

object Acildi { var bitti by mutableStateOf(false) }
/** Logo parlayarak belirir, altında ad. */
@Composable
fun AcilisEkrani() { val a = remember { Animatable(0f) }; val son = remember { Animatable(1f) }
    LaunchedEffect(Unit) { if (!Prefs.hareket) { Acildi.bitti = true; return@LaunchedEffect }; a.animateTo(1f, tween(800, easing = CubicBezierEasing(.2f, .8f, .2f, 1f))); delay(150); son.animateTo(0f, tween(220)); Acildi.bitti = true }
    Column(Modifier.fillMaxSize().graphicsLayer { alpha = son.value }.zemin().clickable(remember { MutableInteractionSource() }, null) { Acildi.bitti = true }, Arrangement.Center, Alignment.CenterHorizontally) {
        Canvas(Modifier.graphicsLayer { alpha = a.value; scaleX = .86f + .14f * a.value; scaleY = scaleX }.size(124.dp).cam(RoundedCornerShape(36.dp), Color(0xFF3A3F47), Color(0xFF0C0E10), 16.dp)) { val k = size.width * .62f / 31f; val b = size.width * .19f; translate(b, b) { scale(k, k, Offset.Zero) { yol("M12 9.500v12l10-6z", Color.White) } } }
        Spacer(Modifier.height(24.dp)); Text("Kadraj", Modifier.graphicsLayer { alpha = a.value; translationY = (1 - a.value) * 14.dp.toPx() }, color = Color.White, fontFamily = Yazi4.Baslik, fontWeight = FontWeight.SemiBold, fontSize = 44.sp, letterSpacing = (-.05).em) } }

/** Dört yazılı sekme; görüntünün üstünde durur. */
@Composable
fun UstCubuk(tab: Int, sag: @Composable RowScope.() -> Unit = {}) = Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp), verticalAlignment = Alignment.CenterVertically) { Row(Modifier.weight(1f).horizontalScroll(rememberScrollState())) { val yb = (18 / (LocalDensity.current.fontScale / 1.04f).coerceIn(1f, 1.6f)).toInt(); listOf("Film", "Müzik", "İndir", "Kitaplık").forEachIndexed { i, ad -> val s = tab == i
    Row(Modifier.heightIn(min = 48.dp).clip(CircleShape).clickable(role = Role.Tab) { AppState.tab = i }.semantics { selected = s }.padding(horizontal = 9.dp), verticalAlignment = Alignment.CenterVertically) { Yz(ad, yb, if (s) Ink else if (Film) PanelSoluk else Muted, s, satir = 1); if (i == 2 && Dl.activeCount > 0) Box(Modifier.padding(start = 4.dp, bottom = 10.dp).size(8.dp).clip(CircleShape).background(Accent)) } } }; sag() }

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
        if (vm.videos.isEmpty()) Column(Modifier.fillMaxSize().statusBarsPadding().padding(top = 8.dp)) { UstCubuk(0); Column(Modifier.padding(20.dp)) { Spacer(Modifier.height(20.dp)); if (vm.loading) CircularProgressIndicator(color = Accent) else { Afis("Kadraj", Modifier.fillMaxWidth().height(220.dp).clip(RoundedCornerShape(34.dp))); Spacer(Modifier.height(20.dp)); Baslik4("Henüz video yok", boy = 42); Yz("Bağlantıdan indirebilir ya da Kitaplık'taki Ağ bölümünden bilgisayardan gönderebilirsin.", 17, Muted); Spacer(Modifier.height(18.dp)); Dugme4("Bağlantıdan indir", Modifier.fillMaxWidth()) { AppState.tab = 2 } } } }
        else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = if (secim) 170.dp else 24.dp)) {
            item { val l = izlenen.ifEmpty { yeni.take(8) }; val pg = rememberPagerState { l.size }
                Box { HorizontalPager(pg, verticalAlignment = Alignment.Top) { i -> val v = l[i]; val p = Prefs.pos(v.key); val d = Prefs.dur(v.key).takeIf { it > 0 } ?: v.duration
                    Box(Modifier.fillMaxWidth().aspectRatio(390f / 656f).combinedClickable(onLongClick = { videoSel = v }) { openInFolder(ctx, vm, v) }) { Thumb(v.copy(duration = 0), Modifier.fillMaxWidth().fillMaxHeight(.915f), showNew = false, kose = 0); Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0x99000000), .2f to Color.Transparent, .5f to Color.Transparent, .84f to Color(0xF0000000), .915f to Bg, 1f to Bg)))
                        Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 24.dp).padding(bottom = 10.dp)) { Baslik4(v.title, boy = if (v.title.length > 24) 44 else if (v.title.length > 13) 60 else 80, renk = Color.White, satir = 2); Yz(kalan(v), 18, Color(0xFFD5DADF), true, Modifier.padding(top = 2.dp), 1)
                            if (p > 0 && d > 0) Box(Modifier.padding(top = 12.dp).fillMaxWidth().height(5.dp).clip(CircleShape).background(CamBeyaz)) { Box(Modifier.fillMaxWidth((p.toFloat() / d).coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape).background(Accent)) }
                            Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) { Row(Modifier.weight(1f).height(58.dp).clip(CircleShape).background(AnaRenk).clickable(role = Role.Button) { openInFolder(ctx, vm, v) }, Arrangement.Center, Alignment.CenterVertically) { Icon(Icons.Filled.PlayArrow, null, tint = AnaYazi); Yz(if (p > 0) "Devam et" else "Oynat", 17, AnaYazi, true, Modifier.padding(start = 8.dp), 1) }; Kare(Icons.Filled.Groups, "Birlikte izle", CamBeyaz, 58) { birlikte = true }; Kare(Icons.Filled.MoreHoriz, "Diğer", CamBeyaz, 58) { videoSel = v } } } } }
                    Row(Modifier.statusBarsPadding().padding(top = 8.dp)) { UstCubuk(0) { Kare(Icons.Filled.Search, "Ara", CamBeyaz) { go(Route.Search) } } }
                    if (l.size > 1) Row(Modifier.align(Alignment.BottomCenter), horizontalArrangement = Arrangement.spacedBy(6.dp)) { repeat(l.size) { i -> Box(Modifier.size(if (i == pg.currentPage) 18.dp else 6.dp, 6.dp).clip(CircleShape).background(if (i == pg.currentPage) Accent else CamBeyaz)) } } } }
            item { LaterCard(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) }; item { LowSpaceCard(vm, go) }
            item { Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 16.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) { Baslik4("Son eklenenler", Modifier.weight(1f), 32); TextButton({ secim = !secim; sec.clear() }) { Yz(if (secim) "Bitti" else "Seç", 17, Accent, true) } } }
            items(yeni.take(if (hepsi) 60 else 8).chunked(2), key = { "s" + it[0].key }) { r -> Row(Modifier.padding(16.dp, 7.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) { r.forEach { v -> val s = v.key in sec; Column(Modifier.weight(1f).combinedClickable(onLongClick = { secim = true; sec.toggle(v.key) }) { if (secim) sec.toggle(v.key) else openInFolder(ctx, vm, v) }.semantics { selected = s }) { Box { Thumb(v, Modifier.fillMaxWidth().aspectRatio(150f / 96f), kose = 22); if (s) Box(Modifier.matchParentSize().clip(RoundedCornerShape(22.dp)).border(3.dp, Accent, RoundedCornerShape(22.dp)).background(Color(0x73000000)), contentAlignment = Alignment.Center) { Box(Modifier.size(40.dp).clip(CircleShape).background(Accent), contentAlignment = Alignment.Center) { Icon(Icons.Filled.Check, "Seçili", tint = OnAcc) } } }; Yz(v.title, 16, kalin = true, modifier = Modifier.padding(4.dp, 8.dp, 4.dp, 0.dp), satir = 1); Yz(kalan(v), 14, Muted, modifier = Modifier.padding(horizontal = 4.dp), satir = 1) } }; if (r.size == 1) Spacer(Modifier.weight(1f)) } }
            if (yeni.size > 8) item { TextButton({ hepsi = !hepsi }, Modifier.padding(start = 12.dp)) { Yz(if (hepsi) "Daha az göster" else "Hepsini göster", 16, Accent, true) } }
            if (favs.isNotEmpty() && !secim) { item { SectionHeader("Favoriler", "Tümü") { go(Route.Favorites) } }; item { LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) { items(favs, key = { it.key }) { v -> Column(Modifier.width(150.dp).clickable { PlayerActivity.open(ctx, favs, favs.indexOf(v)) }) { Thumb(v, Modifier.fillMaxWidth().aspectRatio(150 / 96f), kose = 22); Yz(v.title, 15, satir = 1, modifier = Modifier.padding(4.dp, 6.dp)) } } } } }
            if (!secim) { item { Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 20.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) { Baslik4("Klasörler", Modifier.weight(1f), 32); SortButton { ver++ } } }
                items(folders.chunked(2), key = { "k" + it[0].path }) { r -> Row(Modifier.padding(16.dp, 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) { r.forEach { f -> Box(Modifier.weight(1f)) { FolderTile(f, { go(Route.Videos(f.path)) }, { folderSel = f }) } }; if (r.size == 1) Spacer(Modifier.weight(1f)) } } }
        }
        if (secim) VideoSecim(yeni.take(if (hepsi) 60 else 8), sec, vm, Modifier.align(Alignment.BottomCenter)) { secim = false; sec.clear() }
    }
    folderSel?.let { f -> FolderActions(f, vm, { folderSel = null }) { go(Route.Videos(f.path)) } }; videoSel?.let { v -> VideoActions(v, vm, { videoSel = null }) { openInFolder(ctx, vm, v) } }
}

/** Seçilen videolar için alt çubuk. Silinen, Kadraj'ın her yerinden kalkar ve çöp kutusunda 30 gün bekler. */
@Composable
fun VideoSecim(videos: List<Video>, sec: MutableList<String>, vm: LibVM, modifier: Modifier = Modifier, kapat: () -> Unit) { val ctx = LocalContext.current; val ks = vm.is4(); var d by remember { mutableIntStateOf(0) }; val l = { videos.filter { it.key in sec } }; val var_ = sec.isNotEmpty()
    SelBar(sec.size, videos.size, { if (sec.size == videos.size) sec.clear() else { sec.clear(); sec.addAll(videos.map { it.key }) } }, kapat, modifier) {
        SelAction(Icons.Filled.PlayArrow, "Oynat", enabled = var_) { val x = l(); kapat(); PlayerActivity.open(ctx, x, 0) }; SelAction(Icons.Filled.Favorite, "Favori", enabled = var_) { l().forEach { if (!Favs.has(it.key)) Favs.toggle(it.key) }; kapat(); vm.bump() }; SelAction(Icons.AutoMirrored.Filled.PlaylistAdd, "Listeye", enabled = var_) { d = 1 }
        SelAction(Icons.Filled.Share, "Paylaş", enabled = var_) { ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND_MULTIPLE).setType("video/*").putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(l().map { it.uri })).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Paylaş")) }; SelAction(Icons.Filled.Lock, "Gizle", enabled = var_) { d = 2 }; SelAction(Icons.Filled.Delete, "Sil", Kotu, var_) { d = 3 } }
    if (d == 1) PlaylistPickerDialog(sec.toList()) { d = 0; kapat() }
    if (d == 2 || d == 3) { val n = sec.size; AlertDialog({ d = 0 }, title = { Baslik4(if (d == 2) "$n video gizlensin mi?" else "$n video silinsin mi?", boy = 28, satir = 2) }, text = { Yz(if (d == 2) "Yalnız şifreli Gizli klasörde görünür. Kadraj kaldırılırsa gizli videolar da silinir." else if (Prefs.useTrash) "Çöp kutusunda 30 gün bekler, oradan geri alabilirsin." else "Kalıcı olarak silinir, geri gelmez.") }, confirmButton = { TextButton({ val x = l(); val giz = d == 2; d = 0; kapat(); ks.launch { val k = withContext(Dispatchers.IO) { x.count { if (giz) Library.moveToPrivate(ctx, it.path, it.uri) else Library.delete(ctx, it) } }; toast(ctx, "$k video ${if (giz) "gizlendi" else "silindi"}"); vm.reload() } }) { Text(if (d == 2) "Gizle" else "Sil") } }, dismissButton = { TextButton({ d = 0 }) { Text("Vazgeç") } }) } }

// ============================ Kitaplık ============================
@Composable
fun KitaplikEkrani(vm: LibVM, go: (Route) -> Unit) { val ctx = LocalContext.current; val ders = remember(vm.videos) { vm.videos.filter { K3.isLesson(it.path) } }; val yer = remember(vm.ver, vm.videos) { storageUse() }; val vb = remember(vm.videos) { vm.videos.sumOf { it.size } }; val mb = remember(vm.songs) { vm.songs.sumOf { it.size } }; val cop = remember(vm.ver) { runCatching { Trash.list(ctx).size }.getOrDefault(0) }; val fav = remember(vm.ver) { Favs.all().size }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(top = 8.dp, bottom = 28.dp)) { UstCubuk(3) { Kare(Icons.Filled.Tune, "Ayarlar", CamBeyaz) { go(Route.Ayar4) } }; Column(Modifier.padding(16.dp, 14.dp)) {
        val kart: @Composable RowScope.(ImageVector, String, String, Int, () -> Unit) -> Unit = { ic, ad, alt, i, f -> Column(Modifier.weight(1f).fillMaxHeight().gir(i).heightIn(min = 124.dp).kadrajKaro(30).clickable(role = Role.Button, onClick = f).padding(18.dp, 18.dp), verticalArrangement = Arrangement.SpaceBetween) { Icon(ic, null, Modifier.size(27.dp), tint = Accent); Column(Modifier.padding(top = 16.dp)) { Yz(ad, 17, kalin = true); Yz(alt, 15, Muted) } } }
        val sat: @Composable (@Composable RowScope.() -> Unit) -> Unit = { ic -> Row(Modifier.padding(bottom = 12.dp).height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(12.dp), content = ic) }
        sat { kart(Icons.Filled.Movie, "Filmler ve diziler", "${vm.videos.size - ders.size} video", 0) { go(Route.SeriesR) }; kart(Icons.Filled.School, "Ders videoları", "${ders.size} video", 1) { go(Route.Dersler) } }
        sat { kart(Icons.Filled.FavoriteBorder, "Favoriler", if (fav == 0) "Henüz yok" else "$fav öğe", 2) { go(Route.Favorites) }; kart(Icons.AutoMirrored.Filled.PlaylistPlay, "Listeler", "Kendi sıran", 3) { PlNew.music = false; go(Route.Playlists) } }
        sat { kart(Icons.Filled.Lock, "Gizli klasör", "PIN ve parmak iziyle", 4) { go(Route.Private) }; kart(Icons.Filled.Computer, "Yayın ve ağ", "Bilgisayar, tarayıcı", 5) { go(Route.Net) } }
        Column(Modifier.fillMaxWidth().gir(6).kadrajKaro(30).padding(20.dp, 18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) { Row { Yz("Depolama", 18, kalin = true, modifier = Modifier.weight(1f)); Yz("${fmtSize(yer.second - yer.first)} boş", 16, Muted) }
            Row(Modifier.fillMaxWidth().height(11.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) { val t = yer.second.coerceAtLeast(1).toFloat(); listOf(vb / t to AnaRenk, mb / t to Accent, ((yer.first - vb - mb).coerceAtLeast(0) / t) to Gri).forEach { (o, c) -> if (o > .004f) Box(Modifier.weight(o).fillMaxHeight().clip(CircleShape).background(c)) }; val b = (yer.second - yer.first) / t; if (b > .004f) Box(Modifier.weight(b).fillMaxHeight().clip(CircleShape).background(CamBeyaz)) }
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) { Yz("Film ${fmtSize(vb)}", 15, AnaRenk, satir = 1); Yz("Müzik ${fmtSize(mb)}", 15, Accent, modifier = Modifier.weight(1f, false), satir = 1); if (LocalDensity.current.fontScale < 1.15f) Yz("Diğer", 15, Muted, satir = 1) }; Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Dugme4("Tekrarları bul", Modifier.weight(1f), Surf2, boy = 48) { go(Route.DupR) }; Dugme4("Yer aç", Modifier.weight(1f), Surf2, boy = 48) { go(Route.CleanupR) } } }; Spacer(Modifier.height(12.dp))
        Liste { Satirlik("Geçmiş", "İzlediklerin ve dinlediklerin", Icons.Filled.History) { go(Route.ListenHistR) }; Satirlik("İstatistikler", "Kaç saat, en çok ne", Icons.Filled.BarChart) { go(Route.StatsR) }; Satirlik("Çöp kutusu", "30 gün saklanır", Icons.Filled.Delete, if (cop > 0) "$cop" else "") { go(Route.TrashR) }; Satirlik("Bütün ayarlar", "Oynatıcı, müzik, altyazı, Köprü", Icons.Filled.Settings) { go(Route.More) } } } } }

@Composable
fun DerslerEkrani(vm: LibVM, back: () -> Unit) { val ctx = LocalContext.current; val l = remember(vm.videos, vm.ver) { Library.sort(vm.videos.filter { K3.isLesson(it.path) }) }; if (l.isEmpty()) Page("Ders videoları", back) { Empty(Icons.Filled.School, "Adında ya da klasöründe \"ders\", \"kurs\", \"lecture\" gibi kelimeler geçen videolar burada toplanır.") } else VideoList(l, vm, "Ders videoları", back) { PlayerActivity.open(ctx, l, it) } }

// ============================ Müzik: plak ============================
@Composable
fun PlakKarti(vm: LibVM) { if (!Film || vm.songs.isEmpty()) return; val ctx = LocalContext.current; val caliyor = NowState.hasItem && NowState.isMusic; val s = Music.byKey(NowState.key); var sf by remember { mutableFloatStateOf(0f) }; var sur by remember { mutableStateOf<Float?>(null) }; var top by remember { mutableLongStateOf(0L) }
    LaunchedEffect(NowState.ver, NowState.playing) { while (true) { Engine.player?.let { p -> top = p.duration.coerceAtLeast(0); sf = if (p.duration > 0) p.currentPosition.toFloat() / p.duration else 0f }; delay(500) } }
    Column(Modifier.fillMaxWidth().padding(24.dp, 10.dp)) { val ac = { if (caliyor) AppState.showNow = true else Engine.playSongs(ctx, vm.songs, vm.songs.indices.random(), shuffle = true) }
        Box(Modifier.align(Alignment.CenterHorizontally).fillMaxWidth(.86f).widthIn(max = 330.dp).aspectRatio(1f).shadow(26.dp, RoundedCornerShape(40.dp), ambientColor = Color(0xFF82B4C3), spotColor = Color(0xFF82B4C3)).clip(RoundedCornerShape(40.dp)).clickable(onClickLabel = "Çalan ekranını aç", onClick = ac)) { if (caliyor) ArtImage(NowState.key, s?.uri, s?.path ?: NowState.key.takeIf { it.startsWith("/") }, Modifier.fillMaxSize(), RoundedCornerShape(40.dp), 512) else Kureler(Modifier.fillMaxSize()) }
        Row(Modifier.fillMaxWidth().padding(top = 22.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f).padding(end = 12.dp)) { Baslik4(if (caliyor) NowState.title else "Karışık çal", boy = 40, satir = 2); Yz(if (caliyor) NowState.artist.ifEmpty { "Bilinmeyen sanatçı" } else "${vm.songs.size} şarkı hazır", 18, Muted, satir = 1) }; if (caliyor) { val f = Favs.has(NowState.key); IconButton({ Favs.toggle(NowState.key); vm.bump() }) { Icon(if (f) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, "Beğen", tint = if (f) Accent else Ink) } } }
        if (caliyor) { SeekLine(sur ?: sf, Modifier.padding(top = 10.dp), active = Accent, track = CamBeyaz, thick = 6.dp, onDrag = { sur = it }, onDone = { f -> Engine.player?.let { it.seekTo((f * it.duration.coerceAtLeast(0)).toLong()) }; sf = f; sur = null }); Row { Yz(fmtTime(((sur ?: sf) * top).toLong()), 15, kalin = true, modifier = Modifier.weight(1f)); Yz(fmtTime(top), 15, Muted) } }
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) { val y: @Composable (ImageVector, String, Int, Color, () -> Unit) -> Unit = { i, ad, b, r, f -> Box(Modifier.size(56.dp).clip(CircleShape).clickable(role = Role.Button, onClick = f), contentAlignment = Alignment.Center) { Icon(i, ad, Modifier.size(b.dp), tint = r) } }
            y(Icons.Filled.Lyrics, "Sözler ve sıra", 24, Muted) { if (caliyor) AppState.showNow = true else ac() }; y(Icons.Filled.SkipPrevious, "Önceki", 34, Ink) { Engine.player?.let { if (it.currentPosition > 4000 || !it.hasPreviousMediaItem()) it.seekTo(0) else it.seekToPreviousMediaItem() } }; Box(Modifier.size(84.dp).clip(CircleShape).background(AnaRenk).clickable(role = Role.Button) { if (caliyor) Engine.player?.let { if (it.isPlaying) it.pause() else it.play() } else ac() }, contentAlignment = Alignment.Center) { Icon(if (NowState.playing && caliyor) Icons.Filled.Pause else Icons.Filled.PlayArrow, "Çal", Modifier.size(42.dp), tint = AnaYazi) }; y(Icons.Filled.SkipNext, "Sonraki", 34, Ink) { Engine.player?.seekToNextMediaItem() }; y(Icons.Filled.Equalizer, "Ekolayzer", 24, Muted) { AppState.eqSheet = true } } } }

// ============================ İndir ============================
@Composable
fun BaglantiKutusu(metin: String, yaz: (String) -> Unit, yapistir: () -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = 62.dp).clip(RoundedCornerShape(31.dp)).background(CamBeyaz).padding(start = 18.dp, end = 7.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Filled.Link, null, tint = Accent); Box(Modifier.weight(1f).padding(horizontal = 12.dp)) { if (metin.isEmpty()) Yz("Bağlantıyı yapıştır", 17, PanelSoluk, satir = 1); BasicTextField(metin, yaz, Modifier.fillMaxWidth().semantics { contentDescription = "Bağlantı" }, textStyle = TextStyle(Ink, 17.sp, fontFamily = Yazi4.Govde), maxLines = 5, cursorBrush = SolidColor(Accent)) }; Box(Modifier.heightIn(min = 48.dp).clip(CircleShape).background(AnaRenk).clickable(role = Role.Button) { if (metin.isEmpty()) yapistir() else yaz("") }.padding(18.dp, 6.dp), contentAlignment = Alignment.Center) { Yz(if (metin.isEmpty()) "Yapıştır" else "Temizle", 16, AnaYazi, true) } }
// ============================ Oynatıcı: dikey panel ============================
@Composable
fun DikDenetim(a: PlayerActivity) { val ui = a.ui; val beyaz = Color.White; Box(Modifier.fillMaxSize()) {
    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(.52f).background(Brush.verticalGradient(0f to Color.Transparent, .45f to Color(0xD9000000), 1f to Color.Black)))
    Row(Modifier.align(Alignment.TopCenter).fillMaxWidth().background(Brush.verticalGradient(listOf(Color(0xB3000000), Color.Transparent))).statusBarsPadding().padding(8.dp, 10.dp, 16.dp, 22.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { val y: @Composable (ImageVector, String, Boolean, () -> Unit) -> Unit = { i, ad, on, f -> Box(Modifier.size(46.dp).clip(CircleShape).background(if (on) VAccent else Color(0x59101418)).background(if (on) Color.Transparent else CamBeyaz).clickable(role = Role.Button, onClick = f), contentAlignment = Alignment.Center) { Icon(i, ad, Modifier.size(22.dp), tint = if (on) VOnAcc else beyaz) } }
        IconButton({ a.closePlayer() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Geri", tint = beyaz) }; Column(Modifier.weight(1f)) { Baslik4(ui.title, boy = 29, renk = beyaz); if (ui.sleepLabel.isNotEmpty()) Yz("Uyku ${ui.sleepLabel}", 14, PanelSoluk) }; if (a.isWeb) y(Icons.Filled.Download, "İndir", true) { ui.sheet = Sheet.DOWNLOAD }; y(if (ui.fav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, "Favori", ui.fav) { a.toggleFav() }; Box(Modifier.size(46.dp).clip(CircleShape).background(Color(0x59101418)).background(CamBeyaz), contentAlignment = Alignment.Center) { CastButton() }; y(Icons.Filled.MoreHoriz, "Diğer", false) { ui.sheet = Sheet.MORE } }
    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().clickable(remember { MutableInteractionSource() }, null) { ui.poke++ }.navigationBarsPadding().padding(20.dp, 0.dp, 20.dp, 18.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) { SeekBar(a)
        if (ui.abA >= 0) Yz(if (ui.abB >= 0) "Tekrar aralığı ${fmtTime(ui.abA)} ile ${fmtTime(ui.abB)}" else "Başlangıç ${fmtTime(ui.abA)}, bitiş için tekrar dokun", 14, VAccent)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) { val k: @Composable (Boolean, String, () -> Unit, @Composable () -> Unit) -> Unit = { on, ad, f, ic -> Box(Modifier.size(56.dp).clip(CircleShape).background(if (on) CamBeyaz else Color.Transparent).clickable(onClickLabel = ad, onClick = f).semantics { contentDescription = ad }, contentAlignment = Alignment.Center) { ic() } }
            k(false, "Önceki", { a.prev() }) { Icon(Icons.Filled.SkipPrevious, null, Modifier.size(32.dp), tint = beyaz) }; k(true, "${Prefs.seekStep} saniye geri", { a.seekBy(-Prefs.seekStep * 1000L) }) { Yz("-${Prefs.seekStep}", 17, beyaz, true) }; Box(Modifier.size(90.dp).clip(CircleShape).background(beyaz).clickable { a.togglePlay() }, contentAlignment = Alignment.Center) { Icon(if (ui.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, "Oynat/Duraklat", Modifier.size(44.dp), tint = Color.Black) }; k(true, "${Prefs.seekStep} saniye ileri", { a.seekBy(Prefs.seekStep * 1000L) }) { Yz("+${Prefs.seekStep}", 17, beyaz, true) }; k(false, "Sonraki", { a.next() }) { Icon(Icons.Filled.SkipNext, null, Modifier.size(32.dp), tint = beyaz.copy(alpha = if (ui.hasNext) 1f else .35f)) } }
        Row(Modifier.fillMaxWidth().height(60.dp).clip(CircleShape).background(Color(0x59101418)).background(CamBeyaz).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) { val b: @Composable RowScope.(String, Boolean, () -> Unit) -> Unit = { ad, on, f -> Box(Modifier.weight(1f).height(48.dp).clip(CircleShape).background(if (on) VAccent else Color.Transparent).clickable(role = Role.Button, onClick = f), contentAlignment = Alignment.Center) { Yz(ad, (16 / LocalDensity.current.fontScale.coerceIn(1f, 1.3f)).toInt(), if (on) VOnAcc else beyaz, true, satir = 1) } }
            b("Altyazı", false) { ui.sheet = Sheet.SUBS }; b("Ses", false) { ui.sheet = Sheet.AUDIO }; b(if (ui.speed == 1f) "Hız" else fmtSpeed(ui.speed), ui.speed != 1f) { ui.sheet = Sheet.SPEED }; b("Sahne", false) { ui.sheet = Sheet.SAHNE }; b("Uyku", ui.sleepLabel.isNotEmpty()) { ui.sheet = Sheet.SLEEP } }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { val i: @Composable (ImageVector, String, Boolean, () -> Unit) -> Unit = { ic, ad, on, f -> IconButton(f, Modifier.size(48.dp)) { Icon(ic, ad, Modifier.size(22.dp), tint = if (on) VAccent else PanelSoluk) } }; i(Icons.Filled.LockOpen, "Kilitle", false) { a.lock() }; i(Icons.Filled.AspectRatio, "Görüntü oranı", ui.aspect != 0) { a.cycleAspect() }; i(Icons.Filled.ScreenRotation, "Ekran yönü", false) { a.cycleOrient() }; i(Icons.Filled.BookmarkAdd, "Yer imi", false) { a.addBookmark() }; i(if (ui.repeat == 1) Icons.Filled.RepeatOne else Icons.Filled.Repeat, "Tekrar", ui.repeat > 0) { a.cycleRepeat() }; i(Icons.Filled.PictureInPictureAlt, "Küçük pencere", false) { a.enterPip() } } } } }

// ============================ Ayarlar ============================
@Composable
fun AyarEkrani(vm: LibVM, go: (Route) -> Unit, back: () -> Unit) { val ctx = LocalContext.current; var ver by remember { mutableIntStateOf(0) }; val cop = remember(vm.ver) { runCatching { Trash.list(ctx).size }.getOrDefault(0) }
    val an: @Composable (String, String, ImageVector, Boolean, (Boolean) -> Unit) -> Unit = { ad, alt, ik, ac, f -> val x by animateDpAsState(if (ac) 22.dp else 0.dp, if (Prefs.hareket) tween(200) else snap(), label = "a"); Row(Modifier.fillMaxWidth().toggleable(ac, role = Role.Switch) { f(it); ver++ }.heightIn(min = 66.dp).padding(18.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) { Hale(ik); Column(Modifier.weight(1f).padding(horizontal = 14.dp)) { Yz(ad, 17, kalin = true); Yz(alt, 15, Muted) }; Box(Modifier.size(54.dp, 32.dp).clip(CircleShape).background(if (ac) Accent else Color(0xFF4A525B)).padding(3.dp)) { Box(Modifier.offset(x = x).size(26.dp).clip(CircleShape).background(Color.White)) } } }
    BackHandlerCompat(true, back); Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(16.dp, 8.dp, 16.dp, 28.dp)) { Row(verticalAlignment = Alignment.CenterVertically) { IconButton(back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Geri", tint = Ink) }; Column(Modifier.weight(1f)) { Baslik4("Ayarlar", boy = 36); Yz("Kadraj ${Updater.current(ctx)}", 15, Muted) } }; Spacer(Modifier.height(12.dp)); key(ver) { }; @Suppress("UNUSED_EXPRESSION") ver
        Liste(Modifier.gir()) { an("Otomatik altyazı", "Videonun yanındaki dosya açılır", Icons.Filled.Subtitles, Prefs.autoSub) { Prefs.autoSub = it }; an("Arka planda çal", "Ekran kapanınca sürer", Icons.Filled.Headphones, Prefs.bgPlay) { Prefs.bgPlay = it }; an("Küçük pencere", "Ana ekrana çıkınca video sürer", Icons.Filled.PictureInPictureAlt, Prefs.autoPip) { Prefs.autoPip = it }; an("Mobil veriyle indir", "Kapalıyken yalnız wifi", Icons.Filled.Download, !DlPrefs.wifiOnly) { DlPrefs.wifiOnly = !it }; an("Silinenler çöpe gitsin", "30 gün bekler", Icons.Filled.DeleteOutline, Prefs.useTrash) { Prefs.useTrash = it }; an("Hareketli arayüz", "Kapatınca ekran sabit kalır", Icons.Filled.Animation, Prefs.hareket) { Prefs.hareket = it } }
        Spacer(Modifier.height(12.dp)); Liste(Modifier.gir(1)) { Satirlik("Tema", "Görünüm ve uygulama simgesi", Icons.Filled.Palette, ThemeState.style.name) { go(Route.SettingsPage(3)) }; Satirlik("Çöp kutusu", "Seç, geri al ya da kalıcı sil", Icons.Filled.Delete, if (cop > 0) "$cop" else "") { go(Route.TrashR) }; Satirlik("Bütün ayarlar", "Oynatıcı, müzik, altyazı, Köprü, indirme", Icons.Filled.Settings) { go(Route.More) } } } }
