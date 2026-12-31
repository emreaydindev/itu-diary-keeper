package com.emreaydindev.itudiary

import com.emreaydindev.itudiary.data.FileStore
import com.emreaydindev.itudiary.data.model.ClassSession
import com.emreaydindev.itudiary.data.model.Course
import com.emreaydindev.itudiary.data.model.CourseSource

// Made-up pages and responses in the shape documented by AtaTrkgl/itu-sdk. Not recordings of a real account.

const val SEMESTERS = """{"ogrenciDonemListesi":[
  {"akademikDonemId":795,"akademikDonemAdi":"2025-2026 Bahar","sonAkademikDurumDonemId":true},
  {"akademikDonemId":806,"akademikDonemAdi":"2026-2027 Güz","sonAkademikDurumDonemId":false},
  {"akademikDonemId":817,"akademikDonemAdi":"2026-2027 Bahar","sonAkademikDurumDonemId":false}],"statusCode":0}"""

const val SCHEDULE = """{"kayitSinifResultList":[
  {"crn":"21345","dersKodu":"BLG 223E","dersAdiTR":"Veri Yapıları","dersAdiEN":"Data Structures",
   "donemBaslangicTarihi":"2026-09-21T00:00:00","donemBitisTarihi":"2026-12-27T00:00:00",
   "sinifYerZaman":[
     {"gunKodu":"4","gunAdiTR":"Perşembe","gunAdiEN":"Thursday","baslangicSaati":"13:30","bitisSaati":"15:29","binaKodu":"BBF","mekanAdi":"D5202"},
     {"gunKodu":"2","gunAdiTR":"Salı","gunAdiEN":"Tuesday","baslangicSaati":"08:30:00","bitisSaati":"10:29:00","binaKodu":"BBF","mekanAdi":null,"mekanKapiTabelasi":"D5102"}]},
  {"crn":21400,"dersKodu":"BIT 1","dersAdiTR":"","dersAdiEN":"Graduation Project","sinifYerZaman":null}
],"statusCode":0,"resultCode":null}"""

const val FINALS = """{"finalBilgiList":[
  {"crn":"21345","dersKodu":"BLG 223E","dersAdiTR":"Veri Yapıları","baslangicTarihi":"2027-01-05T09:00:00","bitisTarihi":"2027-01-05T11:00:00",
   "finalMekanList":[{"binaAdi":"Merkezi Derslik","derslikKodu":"A12"},{"binaAdi":"Merkezi Derslik","derslikKodu":"A13"}]},
  {"crn":"21400","dersKodu":"BIT 1","dersAdiTR":"Bitirme","baslangicTarihi":null,"finalMekanList":[]}]}"""

const val NINOVA_HOME = """<html><body><div class="menuErisimAgaci"><ul>
  <li><strong>BLG 223E</strong><ul><li><a href="/Sinif/100.200">CRN: 21345</a></li></ul></li>
  <li><strong>MAT 281E</strong><ul><li><a href="/Sinif/101.201">CRN: 1111</a></li><li><a href="/Sinif/101.202">CRN: 2222</a></li></ul></li>
</ul></div><div class="orta"><a href="/Sinif/999.999">CRN: 9</a></div></body></html>"""

const val NINOVA_HOMEWORK = """<html><body><table id="ctl00_ContentPlaceHolder1_gvOdevListesi">
 <tr><td><h2><a href="/Sinif/100.200/Odev/55">Ödev 1 &amp; Rapor</a></h2>
   <strong>Ders :</strong> <a href="/Sinif/100.200">BLG 223E</a>
   <strong>Teslim Başlangıcı :</strong> 12 Ekim 2026 09:00<br/>
   <strong>Teslim Bitişi :</strong> 22 Ekim 2026 23:59<br/>
   <strong class="uyari">2</strong></td></tr>
 <tr><td><h2><a href="/Sinif/100.200/Odev/56">Süresiz</a></h2><strong>Teslim Bitişi :</strong></td></tr>
</table></body></html>"""

const val NINOVA_INFO = """<html><body><div class="orta"><div class="ic"><h2>Genel Bilgiler</h2>
 <table><tr><td>Ders Kodu</td><td>BLG 223E</td></tr></table><h2>Ders Planı</h2>
 <table><tr><th>Hafta</th><th>Konu</th></tr>
  <tr><td>1</td><td>Diziler ve bağlı listeler</td></tr><tr><td>2</td><td>Yığınlar</td></tr><tr><td>3</td><td></td></tr></table>
</div></div></body></html>"""

const val NINOVA_FILES = """<html><body><div class="orta"><div class="ic"><table class="data">
 <tr><th>Dosyalar</th><th>Boyut</th><th>Tarih</th></tr>
 <tr><td><img src="/images/ikon-pdf.png"/><a href="/Sinif/100.200/DersDosyalari?g1">Hafta1.pdf</a></td><td>1 MB</td><td>21 Eylül 2026 10:00</td></tr>
 <tr><td><img src="/images/klasor.png"/><a href="/Sinif/100.200/DersDosyalari?g2">Slaytlar</a></td><td></td><td></td></tr>
</table></div></div></body></html>"""

// Laid out like the live page, stray inner <form> included.
const val LOGIN_PAGE = """<html><body>
<form method="post" action="./Login.aspx?subSessionId=1&amp;currentURL=https%3a%2f%2fobs.itu.edu.tr%2fback&amp;cookieAdded=true" id="form1">
 <input type="hidden" name="__VIEWSTATE" value="abc+/="/>
 <span id="ctl00_lblMesaj">%ERROR%</span>
 <input type="hidden" name="ctl00${'$'}ContentPlaceHolder1${'$'}hfAppName" value="&#214;ğrenci"/>
 <input type="hidden" name="ctl00${'$'}ContentPlaceHolder1${'$'}hfToken"/>
 <div><form>
  <input name="ctl00${'$'}ContentPlaceHolder1${'$'}tbUserName" type="text"/>
  <input name="ctl00${'$'}ContentPlaceHolder1${'$'}tbPassword" type="password"/>
  <input type="checkbox" name="remember" value="on"/>
  <input type="submit" name="ctl00${'$'}ContentPlaceHolder1${'$'}btnLogin" value="Giriş&#32;/&#32;Login"/>
 </form></div>
</form></body></html>"""

const val IDENTITY_PAGE = """<html><body>
 <div class="card"><table><tr><th>Öğrenci No</th><td>070230329</td></tr><tr><th>Bölüm</th><td>İşletme Mühendisliği</td></tr><tr><th>Seviye</th><td>Lisans</td></tr><tr><th>Durum</th><td>Transfer</td></tr></table><a href="/login/SetIdentity?id=1">Seç</a></div>
 <div class="card"><table><tr><th>Öğrenci No</th><td>150240111</td></tr><tr><th>Bölüm</th><td>Bilgisayar Mühendisliği</td></tr><tr><th>Seviye</th><td>Lisans</td></tr><tr><th>Durum</th><td>Aktif</td></tr></table><a href="/login/SetIdentity?id=2">Seç</a></div>
</body></html>"""

// The first lines have the exact layout of ITU Helper's published lessons.psv.
const val LESSONS_PSV = """10141|ATA 103|Virtual (Online)|Serap Sarıhan|MED MED|Wednesday Friday|08:30/10:29 08:30/10:29|-- --|70|32|BST_LS, CAB_LS
10173|MAT 103|Physical (Face to face)|Fuat Ergezen|MED INB|Monday Tuesday|08:30/11:29 11:30/13:29|A12 A13|127|125|CEV_LS
10761|CAB 492|Physical (Face to face)|-|-|-|-/-|-|100|2|CAB_LS
broken line
21345|BLG 223E|Physical (Face to face)|Ada Yılmaz , Can Öz|BBB|Tuesday|08:30/10:29|D5102|90|80|BLGE_LS"""

const val COURSES_PSV = """MAT 103|Mathematics I|English|4|6|Yok|Yok|text | with a pipe
BLG 223E|Data Structures &amp; Algorithms|English|3|6|Yok|Yok|x"""

class MemoryFiles : FileStore {
    val content = mutableMapOf<String, ByteArray>()
    override suspend fun read(path: String) = content[path]
    override suspend fun write(path: String, bytes: ByteArray) { content[path] = bytes }
    override suspend fun delete(path: String) { content.remove(path) }
}

fun course(id: String = "c1", vararg sessions: ClassSession, limit: Double? = null) =
    Course(id, "BLG 223E", "Data Structures", crn = "21345", sessions = sessions.toList(), source = CourseSource.KEPLER, absenceLimit = limit)

/** Tuesday 08:30-10:29 in BBF. */
val TUESDAY = ClassSession(day = 2, start = 510, end = 629, building = "BBF", room = "D5102")
