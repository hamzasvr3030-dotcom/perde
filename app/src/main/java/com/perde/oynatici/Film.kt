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
    val Govde = FontFamily(Font(R.font.onest_regular, FontWeight.Normal), Font(R.font.onest_medium, FontWeight.Medium), Font(R.font.onest_semibold, FontWeight.SemiBold), Font(R.font.onest_bold, FontWeight.Bold))
    val Baslik = Govde
}
/** Koyu panel: ana ekranın tek önemli karosu, alt çubuk ve görüntünün üstündeki denetimler. */
val Bobin = Color(0xFF2A3034); val Fildisi = Color(0xFFF1F3F3); val PanelSoluk = Color(0xFFB4BCC0); val Kiremit = Color(0xFFD69A83); val Gri = Color(0xFF98A2A7)

@Composable fun Cizim(w: Float, h: Float, modifier: Modifier = Modifier, ciz: DrawScope.() -> Unit) = Canvas(modifier.aspectRatio(w / h)) { val k = size.width / w; scale(k, k, Offset.Zero) { ciz() } }
@Composable fun dongu(ms: Int, geri: Boolean = false): State<Float> { if (!Prefs.hareket) return remember { mutableFloatStateOf(if (geri) .5f else 0f) }; return rememberInfiniteTransition(label = "d").animateFloat(0f, 1f, infiniteRepeatable(tween(ms, easing = if (geri) FastOutSlowInEasing else LinearEasing), if (geri) RepeatMode.Reverse else RepeatMode.Restart), label = "d") }
fun Modifier.gir(sira: Int = 0): Modifier = composed { val a = remember { Animatable(if (Prefs.hareket) 0f else 1f) }; LaunchedEffect(Unit) { a.animateTo(1f, tween(650, sira.coerceAtMost(9) * 70, CubicBezierEasing(.2f, .8f, .2f, 1f))) }; graphicsLayer { alpha = a.value; translationY = (1 - a.value) * 22.dp.toPx() } }
@Composable fun Baslik4(t: String, modifier: Modifier = Modifier, boy: Int = 48, renk: Color = Ink, satir: Int = 1) = Text(t, modifier.semantics { heading() }, color = renk, fontFamily = Yazi4.Baslik, fontWeight = FontWeight.SemiBold, fontSize = (boy * if (boy >= 60) .66f else .7f).sp, lineHeight = (boy * .92f).sp, letterSpacing = (-.02).em, maxLines = satir, overflow = TextOverflow.Ellipsis)
@Composable fun Yz(t: String, boy: Int = 16, renk: Color = Ink, kalin: Boolean = false, modifier: Modifier = Modifier, satir: Int = Int.MAX_VALUE, hiza: TextAlign? = null) = Text(t, modifier, color = renk, fontFamily = Yazi4.Govde, fontSize = boy.sp, lineHeight = (boy * 1.36f).sp, fontWeight = if (kalin) FontWeight.SemiBold else FontWeight.Normal, maxLines = satir, overflow = TextOverflow.Ellipsis, textAlign = hiza)
@Composable fun Dugme4(t: String, modifier: Modifier = Modifier, renk: Color = Accent, yazi: Color = if (renk == Accent) OnAcc else Ink, boy: Int = 52, tikla: () -> Unit) = Box(modifier.heightIn(min = boy.dp).clip(RoundedCornerShape(18.dp)).background(renk).clickable(role = Role.Button, onClick = tikla).padding(14.dp, 6.dp), contentAlignment = Alignment.Center) { Yz(t, 16, yazi, true, satir = 2, hiza = TextAlign.Center) }
@Composable fun Kare(i: ImageVector, ad: String, renk: Color = Surf, tikla: () -> Unit) = Box(Modifier.size(48.dp).clip(RoundedCornerShape(16.dp)).background(renk).clickable(role = Role.Button, onClickLabel = ad, onClick = tikla), contentAlignment = Alignment.Center) { Icon(i, ad, tint = Ink) }

private fun DrawScope.yol(d: String, c: Color) = drawPath(PathParser().parsePathString(d).toPath(), c)
/** Küçük resim gelene kadar (ya da hiç gelmezse) adın ilk harfi durur. */
@Composable
fun Afis(ad: String, modifier: Modifier = Modifier) = BoxWithConstraints(modifier.background(if (Dark) Surf2 else androidx.compose.ui.graphics.lerp(Surf2, Ink, .13f)), contentAlignment = Alignment.Center) { val b = minOf(maxWidth, maxHeight).value * .42f; Text(ad.trim().take(1).uppercase(TR), Modifier.clearAndSetSemantics { }, color = Muted.copy(alpha = .5f), fontFamily = Yazi4.Govde, fontWeight = FontWeight.Light, fontSize = (b / LocalDensity.current.fontScale).sp, lineHeight = (b * 1.1f / LocalDensity.current.fontScale).sp) }

/** Logo: ince çerçeve ve oynat üçgeni. */
@Composable
fun FilmKaresi(modifier: Modifier = Modifier) = Canvas(modifier) { val k = minOf(size.width, size.height) / 112f; scale(k, k, Offset.Zero) { drawRoundRect(Ink, Offset(10f, 24f), Size(92f, 64f), CornerRadius(12f), style = Stroke(5f)); yol("M47 42L71 56L47 70Z", Accent) } }

/** Satırları tek karoda toplar. */
@Composable fun Liste(modifier: Modifier = Modifier, ic: @Composable ColumnScope.() -> Unit) = Column(modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Surf).padding(vertical = 6.dp), content = ic)
@Composable fun CizgiSatir(ad: String, sag: String, modifier: Modifier = Modifier, tikla: () -> Unit) = Row(modifier.clickable(role = Role.Button, onClick = tikla).fillMaxWidth().heightIn(min = 56.dp).padding(18.dp, 6.dp, 12.dp, 6.dp), verticalAlignment = Alignment.CenterVertically) { Yz(ad, 17, modifier = Modifier.weight(1f)); if (sag.isNotEmpty()) Yz(sag, 15, Muted, modifier = Modifier.padding(start = 14.dp), satir = 1); Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.padding(start = 6.dp).size(20.dp), tint = Muted) }

/** Oluklu plak; ortasına kapak gelir. */
@Composable
fun Plak(modifier: Modifier = Modifier, kapak: @Composable BoxScope.() -> Unit) = Box(modifier, contentAlignment = Alignment.Center) {
    Canvas(Modifier.fillMaxSize()) { val r = size.minDimension / 2; drawCircle(Color(0xFF1D2023), r); listOf(.84f, .77f, .69f, .6f).forEach { drawCircle(Color(0xFF24282B), r * it, style = Stroke(r * .015f)) }; drawArc(Color(0xFF3A3F43), -90f, 48f, false, center - Offset(r * .84f, r * .84f), Size(r * 1.68f, r * 1.68f), style = Stroke(r * .037f)); drawArc(Color(0xFF3A3F43), 100f, 30f, false, center - Offset(r * .72f, r * .72f), Size(r * 1.44f, r * 1.44f), style = Stroke(r * .03f)) }
    Box(Modifier.fillMaxSize(.46f).clip(CircleShape).background(Color(0xFF2C3034)), content = { kapak() }); Box(Modifier.fillMaxSize(.055f).clip(CircleShape).background(Fildisi)) }

@Composable
fun Dalga(caliyor: Boolean, modifier: Modifier = Modifier, renk: Color = Accent) { val t = dongu(1000); Canvas(modifier.size(132.dp, 52.dp)) { val a = size.width / 11; for (i in 0 until 11) { val b = (10 + (i * 37) % 42) / 52f; val y = if (caliyor) .3f + .7f * kotlin.math.abs(kotlin.math.sin(t.value * 3.14f + i * .9f)) else .25f; val h = (size.height * b * y).coerceAtLeast(4.dp.toPx()); drawRoundRect(renk, Offset(i * a, size.height - h), Size(a * .6f, h), CornerRadius(2.dp.toPx())) } } }

object Acildi { var bitti by mutableStateOf(false) }
/** Ad belirir, altından ince bir çizgi açılır. */
@Composable
fun AcilisEkrani() { val a = remember { Animatable(0f) }; val son = remember { Animatable(1f) }
    LaunchedEffect(Unit) { if (!Prefs.hareket) { Acildi.bitti = true; return@LaunchedEffect }; a.animateTo(1f, tween(900, easing = CubicBezierEasing(.2f, .8f, .2f, 1f))); delay(150); son.animateTo(0f, tween(220)); Acildi.bitti = true }
    Column(Modifier.fillMaxSize().graphicsLayer { alpha = son.value }.background(Bg).clickable(remember { MutableInteractionSource() }, null) { Acildi.bitti = true }, Arrangement.Center, Alignment.CenterHorizontally) {
        Baslik4("Kadraj", Modifier.graphicsLayer { alpha = a.value }, 78, Ink); Spacer(Modifier.height(18.dp)); Canvas(Modifier.size(120.dp, 2.dp)) { drawRect(Accent, size = Size(size.width * a.value, size.height)) } } }

@Composable
fun AltCubuk(tab: Int, sec: (Int) -> Unit) = Column(Modifier.fillMaxWidth().background(Bg)) { Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp, 8.dp, 16.dp, 12.dp).clip(RoundedCornerShape(24.dp)).background(Bobin).padding(6.dp)) { listOf("Film", "Müzik", "İndir", "Kitaplık").forEachIndexed { i, ad -> val s = tab == i; Row(Modifier.weight(1f).height(52.dp).clip(RoundedCornerShape(18.dp)).background(if (s) Surf else Color.Transparent).clickable(role = Role.Tab) { sec(i) }.semantics { selected = s }, horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) { val f = LocalDensity.current.fontScale; Yz(ad, if (f > 1.15f) (18 / f).toInt() else 16, if (s) Ink else PanelSoluk, s, satir = 1); if (i == 2 && Dl.activeCount > 0) Box(Modifier.padding(start = 6.dp).clip(CircleShape).background(if (s) Bobin else Fildisi).padding(horizontal = 6.dp)) { Yz("${Dl.activeCount}", 13, if (s) Fildisi else Ink, true) } } } } }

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
        if (vm.videos.isEmpty()) Column(Modifier.fillMaxSize().statusBarsPadding().padding(16.dp, 12.dp)) { Baslik4("Kadraj"); Spacer(Modifier.height(20.dp)); if (vm.loading) CircularProgressIndicator(color = Accent) else { FilmKaresi(Modifier.width(220.dp).height(230.dp)); Yz("Telefonda video bulunamadı.", 19, kalin = true); Yz("Bağlantıdan indirebilir ya da Kitaplık'taki Ağ bölümünden bilgisayardan gönderebilirsin.", 17, Muted); Spacer(Modifier.height(16.dp)); Dugme4("Bağlantıdan indir") { AppState.tab = 2 } } }
        else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = if (secim) 170.dp else 24.dp)) {
            item { Row(Modifier.fillMaxWidth().statusBarsPadding().padding(16.dp, 12.dp), verticalAlignment = Alignment.CenterVertically) { Baslik4("Kadraj", Modifier.weight(1f)); Kare(Icons.Filled.Groups, "Birlikte izle") { birlikte = true }; Spacer(Modifier.width(8.dp)); Kare(Icons.Filled.Search, "Ara") { go(Route.Search) } } }
            item { val l = izlenen.ifEmpty { yeni.take(8) }; val pg = rememberPagerState { l.size }
                HorizontalPager(pg, contentPadding = PaddingValues(horizontal = 16.dp), pageSpacing = 12.dp, pageSize = PageSize.Fill, verticalAlignment = Alignment.Top) { i -> val v = l[i]
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Bobin).combinedClickable(onLongClick = { videoSel = v }) { openInFolder(ctx, vm, v) }.padding(8.dp)) { Box(Modifier.fillMaxWidth().aspectRatio(16f / 10f).clip(RoundedCornerShape(18.dp))) { Thumb(v.copy(duration = 0), Modifier.fillMaxSize(), showNew = false) }
                        Row(Modifier.padding(12.dp, 14.dp, 8.dp, 10.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f).padding(end = 12.dp)) { Baslik4(v.title, boy = 34, renk = Fildisi); Yz(kalan(v), 16, PanelSoluk, satir = 1) }; Box(Modifier.size(54.dp).clip(RoundedCornerShape(18.dp)).background(Fildisi), contentAlignment = Alignment.Center) { Icon(Icons.Filled.PlayArrow, "Oynat", tint = Bobin, modifier = Modifier.size(30.dp)) } } } } }
            item { LaterCard(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) }; item { LowSpaceCard(vm, go) }
            item { Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 10.dp, top = 18.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) { Baslik4("Son eklenenler", Modifier.weight(1f), 30); TextButton({ secim = !secim; sec.clear() }) { Yz(if (secim) "Bitti" else "Seç", 17, Accent, true) } } }
            items(yeni.take(if (hepsi) 60 else 9).chunked(3), key = { "s" + it[0].key }) { r -> Row(Modifier.padding(16.dp, 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) { r.forEach { v -> val s = v.key in sec; Column(Modifier.weight(1f).combinedClickable(onLongClick = { secim = true; sec.toggle(v.key) }) { if (secim) sec.toggle(v.key) else openInFolder(ctx, vm, v) }.semantics { selected = s }) { Box { Thumb(v, Modifier.fillMaxWidth().aspectRatio(110f / 150f)); if (s) Box(Modifier.matchParentSize().clip(RoundedCornerShape(12.dp)).border(2.dp, Accent, RoundedCornerShape(12.dp)).background(Color(0x55000000)), contentAlignment = Alignment.Center) { Box(Modifier.size(40.dp).clip(CircleShape).background(Accent), contentAlignment = Alignment.Center) { Icon(Icons.Filled.Check, "Seçili", tint = OnAcc) } } }; Yz(v.title, 15, kalin = true, modifier = Modifier.padding(top = 8.dp), satir = 2) } }; repeat(3 - r.size) { Spacer(Modifier.weight(1f)) } } }
            if (yeni.size > 9) item { TextButton({ hepsi = !hepsi }, Modifier.padding(start = 12.dp)) { Yz(if (hepsi) "Daha az göster" else "Hepsini göster", 16, Accent, true) } }
            if (favs.isNotEmpty() && !secim) { item { SectionHeader("Favoriler", "Tümü") { go(Route.Favorites) } }; item { LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) { items(favs, key = { it.key }) { v -> Column(Modifier.width(150.dp).clickable { PlayerActivity.open(ctx, favs, favs.indexOf(v)) }) { Thumb(v, Modifier.fillMaxWidth().aspectRatio(16 / 9f)); Yz(v.title, 15, satir = 1, modifier = Modifier.padding(top = 6.dp)) } } } } }
            if (!secim) { item { Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 10.dp, top = 22.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) { Baslik4("Klasörler", Modifier.weight(1f), 30); SortButton { ver++ } } }
                items(folders.chunked(2), key = { "k" + it[0].path }) { r -> Row(Modifier.padding(16.dp, 6.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) { r.forEach { f -> Box(Modifier.weight(1f)) { FolderTile(f, { go(Route.Videos(f.path)) }, { folderSel = f }) } }; if (r.size == 1) Spacer(Modifier.weight(1f)) } } }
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
        SelAction(Icons.Filled.Share, "Paylaş", enabled = var_) { ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND_MULTIPLE).setType("video/*").putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(l().map { it.uri })).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Paylaş")) }; SelAction(Icons.Filled.Lock, "Gizle", enabled = var_) { d = 2 }; SelAction(Icons.Filled.Delete, "Sil", Kotu, var_) { d = 3 } }
    if (d == 1) PlaylistPickerDialog(sec.toList()) { d = 0; kapat() }
    if (d == 2 || d == 3) { val n = sec.size; AlertDialog({ d = 0 }, title = { Baslik4(if (d == 2) "$n video gizlensin mi?" else "$n video silinsin mi?", boy = 28, satir = 2) }, text = { Yz(if (d == 2) "Yalnız şifreli Gizli klasörde görünür. Kadraj kaldırılırsa gizli videolar da silinir." else if (Prefs.useTrash) "Çöp kutusunda 30 gün bekler, oradan geri alabilirsin." else "Kalıcı olarak silinir, geri gelmez.") }, confirmButton = { TextButton({ val x = l(); val giz = d == 2; d = 0; kapat(); ks.launch { val k = withContext(Dispatchers.IO) { x.count { if (giz) Library.moveToPrivate(ctx, it.path, it.uri) else Library.delete(ctx, it) } }; toast(ctx, "$k video ${if (giz) "gizlendi" else "silindi"}"); vm.reload() } }) { Text(if (d == 2) "Gizle" else "Sil") } }, dismissButton = { TextButton({ d = 0 }) { Text("Vazgeç") } }) } }

// ============================ Kitaplık ============================
@Composable
fun KitaplikEkrani(vm: LibVM, go: (Route) -> Unit) { val ctx = LocalContext.current; val ders = remember(vm.videos) { vm.videos.filter { K3.isLesson(it.path) } }; val yer = remember(vm.ver, vm.videos) { storageUse() }; val vb = remember(vm.videos) { vm.videos.sumOf { it.size } }; val mb = remember(vm.songs) { vm.songs.sumOf { it.size } }; val cop = remember(vm.ver) { runCatching { Trash.list(ctx).size }.getOrDefault(0) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(16.dp, 12.dp, 16.dp, 28.dp)) { Row(verticalAlignment = Alignment.CenterVertically) { Baslik4("Kitaplık", Modifier.weight(1f)); Kare(Icons.Filled.Tune, "Ayarlar") { go(Route.Ayar4) } }; Spacer(Modifier.height(16.dp))
        val kart: @Composable RowScope.(ImageVector, String, String, Int, () -> Unit) -> Unit = { ic, ad, alt, i, f -> Column(Modifier.weight(1f).fillMaxHeight().gir(i).heightIn(min = 118.dp).clip(RoundedCornerShape(22.dp)).background(Surf).clickable(role = Role.Button, onClick = f).padding(18.dp, 16.dp), verticalArrangement = Arrangement.SpaceBetween) { Icon(ic, null, tint = Muted); Column(Modifier.padding(top = 14.dp)) { Yz(ad, 17, kalin = true); Yz(alt, 14, Muted) } } }
        Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(12.dp)) { kart(Icons.Filled.Movie, "Filmler ve diziler", "${vm.videos.size - ders.size} video", 0) { go(Route.SeriesR) }; kart(Icons.Filled.School, "Ders videoları", "${ders.size} video", 1) { go(Route.Dersler) } }; Spacer(Modifier.height(12.dp))
        Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(12.dp)) { kart(Icons.Filled.MusicNote, "Müzik", "${vm.songs.size} parça", 2) { AppState.tab = 1 }; kart(Icons.Filled.Lock, "Gizli klasör", "PIN ve parmak iziyle", 3) { go(Route.Private) } }; Spacer(Modifier.height(12.dp))
        Column(Modifier.fillMaxWidth().gir(4).clip(RoundedCornerShape(22.dp)).background(Surf).padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { Row { Yz("Telefonda yer", 18, kalin = true, modifier = Modifier.weight(1f)); Yz("${fmtSize(yer.second - yer.first)} boş", 16) }
            Row(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(Surf2)) { val t = yer.second.coerceAtLeast(1).toFloat(); listOf(vb / t to Accent, mb / t to Gri, ((yer.first - vb - mb).coerceAtLeast(0) / t) to Color(0xFFBAC3C6)).forEach { (o, c) -> if (o > .004f) Box(Modifier.weight(o).fillMaxHeight().background(c)) }; val b = (yer.second - yer.first) / t; if (b > .004f) Spacer(Modifier.weight(b)) }
            Yz("Videolar ${fmtSize(vb)}, müzik ${fmtSize(mb)}", 15, Muted); Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Dugme4("Tekrarları bul", Modifier.weight(1f)) { go(Route.DupR) }; Dugme4("Yer aç", Modifier.weight(1f), Surf2) { go(Route.CleanupR) } } }; Spacer(Modifier.height(14.dp))
        Liste {
            CizgiSatir("Favoriler", "") { go(Route.Favorites) }; CizgiSatir("Listeler", "") { PlNew.music = false; go(Route.Playlists) }; CizgiSatir("Ağ, tarayıcı ve bilgisayar", "") { go(Route.Net) }; CizgiSatir("Geçmiş", "") { go(Route.ListenHistR) }; CizgiSatir("İstatistikler", "") { go(Route.StatsR) }; CizgiSatir("Çöp kutusu", if (cop > 0) "$cop" else "") { go(Route.TrashR) }; CizgiSatir("Bütün ayarlar", "") { go(Route.More) } } } }

@Composable
fun DerslerEkrani(vm: LibVM, back: () -> Unit) { val ctx = LocalContext.current; val l = remember(vm.videos, vm.ver) { Library.sort(vm.videos.filter { K3.isLesson(it.path) }) }; if (l.isEmpty()) Page("Ders videoları", back) { Empty(Icons.Filled.School, "Adında ya da klasöründe \"ders\", \"kurs\", \"lecture\" gibi kelimeler geçen videolar burada toplanır.") } else VideoList(l, vm, "Ders videoları", back) { PlayerActivity.open(ctx, l, it) } }

// ============================ Müzik: plak ============================
@Composable
fun PlakKarti(vm: LibVM) { if (!Film || vm.songs.isEmpty()) return; val ctx = LocalContext.current; val caliyor = NowState.hasItem && NowState.isMusic; val s = Music.byKey(NowState.key); val a = remember { mutableFloatStateOf(0f) }; var sf by remember { mutableFloatStateOf(0f) }; var sur by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(NowState.playing) { if (!NowState.playing || !Prefs.hareket) return@LaunchedEffect; var son = 0L; while (true) withFrameNanos { t -> if (son != 0L) a.floatValue = (a.floatValue + (t - son) / 1e9f * 40f) % 360f; son = t } }
    LaunchedEffect(NowState.ver, NowState.playing) { while (true) { Engine.player?.let { p -> sf = if (p.duration > 0) p.currentPosition.toFloat() / p.duration else 0f }; delay(500) } }
    Column(Modifier.fillMaxWidth().padding(16.dp, 8.dp), horizontalAlignment = Alignment.CenterHorizontally) { Plak(Modifier.fillMaxWidth(.72f).widthIn(max = 320.dp).aspectRatio(1f).graphicsLayer { rotationZ = a.floatValue }.clip(CircleShape).clickable(onClickLabel = "Çalan ekranını aç") { if (caliyor) AppState.showNow = true else { Engine.playSongs(ctx, vm.songs, vm.songs.indices.random(), shuffle = true) } }) { if (caliyor) ArtImage(NowState.key, s?.uri, s?.path ?: NowState.key.takeIf { it.startsWith("/") }, Modifier.fillMaxSize(), CircleShape, 256) else Icon(Icons.Filled.MusicNote, null, Modifier.align(Alignment.TopCenter).padding(top = 14.dp), tint = Gri) }
        Spacer(Modifier.height(16.dp)); Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f).padding(end = 12.dp)) { Baslik4(if (caliyor) NowState.title else "Plak hazır", boy = 36, satir = 2); Yz(if (caliyor) NowState.artist.ifEmpty { "Bilinmeyen sanatçı" } else "${vm.songs.size} şarkıdan karışık çal", 17, Muted, satir = 1) }; Dalga(NowState.playing && caliyor) }
        if (caliyor) SeekLine(sur ?: sf, Modifier.padding(top = 8.dp), active = Accent, track = Surf2, thick = 7.dp, onDrag = { sur = it }, onDone = { f -> Engine.player?.let { it.seekTo((f * it.duration.coerceAtLeast(0)).toLong()) }; sf = f; sur = null })
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(26.dp), verticalAlignment = Alignment.CenterVertically) { val y: @Composable (ImageVector, String, () -> Unit) -> Unit = { i, ad, f -> Box(Modifier.size(58.dp).clip(CircleShape).background(Surf).clickable(onClick = f), contentAlignment = Alignment.Center) { Icon(i, ad, Modifier.size(30.dp), tint = Ink) } }
            y(Icons.Filled.SkipPrevious, "Önceki") { Engine.player?.let { if (it.currentPosition > 4000 || !it.hasPreviousMediaItem()) it.seekTo(0) else it.seekToPreviousMediaItem() } }; Box(Modifier.size(78.dp).clip(CircleShape).background(Accent).clickable { if (caliyor) Engine.player?.let { if (it.isPlaying) it.pause() else it.play() } else Engine.playSongs(ctx, vm.songs, vm.songs.indices.random(), shuffle = true) }, contentAlignment = Alignment.Center) { Icon(if (NowState.playing && caliyor) Icons.Filled.Pause else Icons.Filled.PlayArrow, "Çal", Modifier.size(42.dp), tint = OnAcc) }; y(Icons.Filled.SkipNext, "Sonraki") { Engine.player?.seekToNextMediaItem() } }
        if (caliyor) Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) { Dugme4("Sözler ve sıra", Modifier.weight(1f), Surf) { AppState.showNow = true }; Dugme4("Ekolayzer", Modifier.weight(1f), Surf) { AppState.eqSheet = true } } } }

// ============================ İndir ============================
@Composable
fun BaglantiKutusu(metin: String, yaz: (String) -> Unit, yapistir: () -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).clip(RoundedCornerShape(22.dp)).background(Surf).padding(start = 18.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) { Box(Modifier.weight(1f)) { if (metin.isEmpty()) Yz("Bağlantıyı yapıştır", 18, Muted); BasicTextField(metin, yaz, Modifier.fillMaxWidth().semantics { contentDescription = "Bağlantı" }, textStyle = TextStyle(Ink, 18.sp, fontFamily = Yazi4.Govde), maxLines = 5, cursorBrush = SolidColor(Accent)) }; Spacer(Modifier.width(10.dp)); Box(Modifier.heightIn(min = 48.dp).clip(CircleShape).background(Accent).clickable(role = Role.Button) { if (metin.isEmpty()) yapistir() else yaz("") }.padding(18.dp, 6.dp), contentAlignment = Alignment.Center) { Yz(if (metin.isEmpty()) "Yapıştır" else "Temizle", 17, OnAcc, true) } }
// ============================ Oynatıcı: dikey panel ============================
@Composable
fun DikDenetim(a: PlayerActivity) { val ui = a.ui; Box(Modifier.fillMaxSize()) {
    Row(Modifier.align(Alignment.TopCenter).fillMaxWidth().statusBarsPadding().padding(18.dp, 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { val y: @Composable (ImageVector, String, Boolean, () -> Unit) -> Unit = { i, ad, on, f -> Box(Modifier.size(48.dp).clip(CircleShape).background(if (on) VAccent else Bobin).clickable(onClick = f), contentAlignment = Alignment.Center) { Icon(i, ad, tint = if (on) VOnAcc else Color(0xFFF1F3F3)) } }
        y(Icons.AutoMirrored.Filled.ArrowBack, "Geri", false) { a.closePlayer() }; Spacer(Modifier.weight(1f)); if (a.isWeb) y(Icons.Filled.Download, "İndir", true) { ui.sheet = Sheet.DOWNLOAD }; y(if (ui.fav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, "Favori", ui.fav) { a.toggleFav() }; Box(Modifier.size(48.dp).clip(CircleShape).background(Bobin), contentAlignment = Alignment.Center) { CastButton() }; y(Icons.Filled.MoreHoriz, "Diğer", false) { ui.sheet = Sheet.MORE } }
    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Bobin).clickable(remember { MutableInteractionSource() }, null) { ui.poke++ }.navigationBarsPadding().padding(bottom = 12.dp)) { Spacer(Modifier.height(8.dp)); Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { Spacer(Modifier.height(2.dp)); Baslik4(ui.title, boy = if (ui.title.length > 34) 26 else 34, renk = Color(0xFFF1F3F3), satir = 2); SeekBar(a)
        if (ui.abA >= 0) Yz(if (ui.abB >= 0) "Tekrar aralığı ${fmtTime(ui.abA)} ile ${fmtTime(ui.abB)}" else "Başlangıç ${fmtTime(ui.abA)}, bitiş için tekrar dokun", 14, VAccent)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) { val k: @Composable (Boolean, String, () -> Unit, @Composable () -> Unit) -> Unit = { on, ad, f, ic -> Box(Modifier.size(56.dp).clip(CircleShape).background(if (on) Color(0xFF444C51) else Color.Transparent).clickable(onClickLabel = ad, onClick = f).semantics { contentDescription = ad }, contentAlignment = Alignment.Center) { ic() } }
            k(false, "Önceki", { a.prev() }) { Icon(Icons.Filled.SkipPrevious, null, tint = Color(0xFFF1F3F3)) }; k(true, "${Prefs.seekStep} saniye geri", { a.seekBy(-Prefs.seekStep * 1000L) }) { Yz("-${Prefs.seekStep}", 17, Color(0xFFF1F3F3), true) }; Box(Modifier.size(82.dp).clip(CircleShape).background(VAccent).clickable { a.togglePlay() }, contentAlignment = Alignment.Center) { Icon(if (ui.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, "Oynat/Duraklat", Modifier.size(44.dp), tint = VOnAcc) }; k(true, "${Prefs.seekStep} saniye ileri", { a.seekBy(Prefs.seekStep * 1000L) }) { Yz("+${Prefs.seekStep}", 17, Color(0xFFF1F3F3), true) }; k(false, "Sonraki", { a.next() }) { Icon(Icons.Filled.SkipNext, null, tint = Color(0xFFF1F3F3).copy(alpha = if (ui.hasNext) 1f else .35f)) } }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { val z = Color(0xFF444C51); val y = Color(0xFFF1F3F3); Dugme4("Altyazı", Modifier.weight(1f), z, y) { ui.sheet = Sheet.SUBS }; Dugme4("Ses", Modifier.weight(1f), z, y) { ui.sheet = Sheet.AUDIO }; Dugme4("Hız ${fmtSpeed(ui.speed)}", Modifier.weight(1f), if (ui.speed != 1f) VAccent else z, if (ui.speed != 1f) VOnAcc else y) { ui.sheet = Sheet.SPEED } }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { val i: @Composable (ImageVector, String, Boolean, () -> Unit) -> Unit = { ic, ad, on, f -> IconButton(f, Modifier.size(48.dp)) { Icon(ic, ad, tint = if (on) VAccent else Color(0xFFB4BCC0)) } }; i(Icons.Filled.LockOpen, "Kilitle", false) { a.lock() }; i(Icons.Filled.AspectRatio, "Görüntü oranı", ui.aspect != 0) { a.cycleAspect() }; i(Icons.Filled.ScreenRotation, "Ekran yönü", false) { a.cycleOrient() }; i(Icons.Filled.MovieCreation, "Sahneyi yakala", false) { ui.sheet = Sheet.SAHNE }; i(Icons.Filled.BookmarkAdd, "Yer imi", false) { a.addBookmark() }; i(if (ui.repeat == 1) Icons.Filled.RepeatOne else Icons.Filled.Repeat, "Tekrar", ui.repeat > 0) { a.cycleRepeat() }; i(Icons.Filled.PictureInPictureAlt, "Küçük pencere", false) { a.enterPip() } } } } } }

// ============================ Ayarlar ============================
@Composable
fun AyarEkrani(vm: LibVM, go: (Route) -> Unit, back: () -> Unit) { val ctx = LocalContext.current; var ver by remember { mutableIntStateOf(0) }; val cop = remember(vm.ver) { runCatching { Trash.list(ctx).size }.getOrDefault(0) }
    val an: @Composable (String, String, Boolean, Int, (Boolean) -> Unit) -> Unit = { ad, alt, ac, i, f -> val x by animateDpAsState(if (ac) 24.dp else 0.dp, if (Prefs.hareket) tween(200) else snap(), label = "a"); Row(Modifier.fillMaxWidth().gir(i).heightIn(min = 72.dp).clip(RoundedCornerShape(22.dp)).background(Surf).toggleable(ac, role = Role.Switch) { f(it); ver++ }.padding(18.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Yz(ad, 18, kalin = true); Yz(alt, 15, Muted) }; Spacer(Modifier.width(14.dp)); Box(Modifier.size(56.dp, 32.dp).clip(CircleShape).background(if (ac) Accent else Color(0xFF98A2A7)).padding(4.dp)) { Box(Modifier.offset(x = x).size(24.dp).clip(CircleShape).background(Color.White)) } } }
    val st: @Composable (String, String, Int, String, () -> Unit) -> Unit = { ad, alt, i, sag, f -> Row(Modifier.fillMaxWidth().gir(i).heightIn(min = 72.dp).clip(RoundedCornerShape(22.dp)).background(Surf).clickable(role = Role.Button, onClick = f).padding(18.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Yz(ad, 18, kalin = true); Yz(alt, 15, Muted) }; Spacer(Modifier.width(10.dp)); if (sag.isNotEmpty()) Yz(sag, 17, kalin = true); Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Ink) } }
    BackHandlerCompat(true, back); Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(16.dp, 12.dp, 16.dp, 28.dp)) { Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Baslik4("Ayarlar", boy = 42); Yz("Kadraj ${Updater.current(ctx)}", 18, Muted) } }; Spacer(Modifier.height(14.dp)); key(ver) { }; Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { @Suppress("UNUSED_EXPRESSION") ver
        an("Otomatik altyazı", "Videonun yanındaki altyazı dosyası açılır", Prefs.autoSub, 0) { Prefs.autoSub = it }; an("Arka planda çal", "Ekran kapanınca sürer", Prefs.bgPlay, 1) { Prefs.bgPlay = it }; an("Küçük pencere", "Ana ekrana çıkınca video sürer", Prefs.autoPip, 2) { Prefs.autoPip = it }; an("Mobil veriyle indir", "Kapalıyken yalnız wifi", !DlPrefs.wifiOnly, 3) { DlPrefs.wifiOnly = !it }; an("Silinenler çöpe gitsin", "30 gün bekler", Prefs.useTrash, 4) { Prefs.useTrash = it }; an("Hareketli arayüz", "Kapatınca ekran sabit kalır", Prefs.hareket, 5) { Prefs.hareket = it }
        st("Çöp kutusu", "Seç, geri al ya da kalıcı sil", 6, if (cop > 0) "$cop" else "") { go(Route.TrashR) }; st("Tema", "Görünüm ve uygulama simgesi", 7, ThemeState.style.name) { go(Route.SettingsPage(3)) }; st("Bütün ayarlar", "Oynatıcı, müzik, altyazı, Köprü, indirme", 8, "") { go(Route.More) } } } }
