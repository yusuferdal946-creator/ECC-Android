package dev.ecc.android

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * ECC for Android: a control panel over the REAL ECC sources (catalog is generated from
 * agents/, commands/, skills/ at build time). Execution is delegated to Termux; this app
 * never runs commands itself, never holds API keys, and asks before every run.
 */
class MainActivity : Activity() {
    private data class Entry(val kind: String, val id: String, val desc: String)

    private val termuxBash = "/data/data/com.termux/files/usr/bin/bash"
    private val termuxPerm = "com.termux.permission.RUN_COMMAND"
    private lateinit var catalog: JSONObject
    private lateinit var list: ListView
    private lateinit var search: EditText
    private lateinit var content: LinearLayout
    private var tab = "agents"
    private var shown: List<Entry> = emptyList()

    private val prefs get() = getSharedPreferences("ecc", Context.MODE_PRIVATE)
    private val historyFile get() = File(filesDir, "history.json")
    private val errorFile get() = File(filesDir, "errors.log")

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        catalog = try {
            JSONObject(assets.open("catalog.json").bufferedReader().use { it.readText() })
        } catch (e: Exception) {
            logError("catalog load failed: $e"); JSONObject("{\"agents\":[],\"commands\":[],\"skills\":[]}")
        }
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 48, 0, 0) }
        val bar = LinearLayout(this)
        for ((key, label) in listOf("agents" to "Ajanlar", "skills" to "Skills", "commands" to "Komutlar",
            "history" to "Geçmiş", "reports" to "Raporlar", "settings" to "Ayarlar")) {
            bar.addView(Button(this).apply { text = label; setOnClickListener { tab = key; render() } })
        }
        root.addView(HorizontalScrollView(this).apply { addView(bar) })
        search = EditText(this).apply { hint = "Ara…"; inputType = InputType.TYPE_CLASS_TEXT }
        search.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { render(keepSearch = true) }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        root.addView(search)
        content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(content, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        render()
    }

    private fun render(keepSearch: Boolean = false) {
        if (!keepSearch) search.setText("")
        content.removeAllViews()
        when (tab) {
            "agents", "skills", "commands" -> showCatalog()
            "history" -> showText(historySummary())
            "reports" -> showText(report())
            "settings" -> showSettings()
        }
        search.visibility = if (tab in listOf("agents", "skills", "commands")) View.VISIBLE else View.GONE
    }

    private fun showCatalog() {
        val q = search.text.toString().trim().lowercase(Locale.ROOT)
        val arr = catalog.getJSONArray(tab)
        val items = (0 until arr.length()).map { arr.getJSONObject(it) }
            .map { Entry(tab, it.getString("id"), it.optString("description")) }
            .filter { q.isEmpty() || it.id.contains(q) || it.desc.lowercase(Locale.ROOT).contains(q) }
        shown = items
        content.addView(TextView(this).apply { text = "  ${items.size} öğe (ECC ${catalog.optString("version")})" })
        list = ListView(this)
        list.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_2, android.R.id.text1,
            items.map { it.id })
        list.setOnItemClickListener { _, _, pos, _ -> showDetail(shown[pos]) }
        content.addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
    }

    private fun showDetail(e: Entry) {
        val dir = e.kind
        val text = try { assets.open("ecc/$dir/${e.id}.md").bufferedReader().use { it.readText() } }
        catch (ex: Exception) { logError("read ${e.id}: $ex"); "(dosya okunamadı)" }
        val tv = TextView(this).apply { this.text = text; setPadding(32, 16, 32, 16); setTextIsSelectable(true) }
        AlertDialog.Builder(this).setTitle(e.id).setView(ScrollView(this).apply { addView(tv) })
            .setPositiveButton("Termux'ta çalıştır") { _, _ -> askTask(e) }
            .setNegativeButton("Kapat", null).show()
    }

    private fun askTask(e: Entry) {
        val input = EditText(this).apply { hint = "Görev / argüman"; minLines = 3; gravity = Gravity.TOP }
        AlertDialog.Builder(this).setTitle("${e.id}: görev").setView(input)
            .setPositiveButton("İleri") { _, _ -> confirmRun(e, input.text.toString().trim()) }
            .setNegativeButton("İptal", null).show()
    }

    private fun buildArgv(e: Entry, task: String): List<String> {
        val cli = (prefs.getString("cli", "claude -p") ?: "claude -p").trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val eccHome = prefs.getString("eccHome", "~/ecc") ?: "~/ecc"
        val prompt = when (e.kind) {
            "agents" -> "Use the ECC agent definition at $eccHome/agents/${e.id}.md and act as that agent. Task: $task"
            "skills" -> "Follow the ECC skill at $eccHome/skills/${e.id}/SKILL.md. Task: $task"
            else -> "Run the ECC command /${e.id} defined at $eccHome/commands/${e.id}.md. Arguments: $task"
        }
        return cli + prompt   // prompt is ONE argv element: never interpolated into a shell string
    }

    private fun confirmRun(e: Entry, task: String) {
        val argv = buildArgv(e, task)
        val risky = Regex("""\b(rm\s+-rf|sudo|chmod\s+777|curl[^|]*\|\s*(ba)?sh|git\s+push|--force|dd\s+if=)""").containsMatchIn(task)
        val msg = (if (risky) "⚠ Görev riskli görünen ifadeler içeriyor.\n\n" else "") +
            "Termux'ta şu komut çalıştırılacak:\n\n" + argv.joinToString(" ") { "'" + it.replace("'", "'\\''") + "'" } +
            "\n\nAI aracı kendi araç izinlerini ayrıca sorabilir. Devam edilsin mi?"
        AlertDialog.Builder(this).setTitle("Onay gerekli").setMessage(msg)
            .setPositiveButton("Çalıştır") { _, _ -> runInTermux(e, argv) }
            .setNegativeButton("İptal", null).show()
    }

    private fun runInTermux(e: Entry, argv: List<String>) {
        if (!termuxInstalled()) { status(e, argv, "HATA: Termux yüklü değil"); return }
        if (checkSelfPermission(termuxPerm) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(termuxPerm), 1)
            status(e, argv, "İzin istendi; verdikten sonra tekrar deneyin"); return
        }
        try {
            val i = Intent("com.termux.RUN_COMMAND").setClassName("com.termux", "com.termux.app.RunCommandService")
            i.putExtra("com.termux.RUN_COMMAND_PATH", termuxBash)
            i.putExtra("com.termux.RUN_COMMAND_ARGUMENTS", arrayOf("-lc", "exec \"\$@\"", "ecc") + argv)
            i.putExtra("com.termux.RUN_COMMAND_BACKGROUND", false)   // user sees the live session in Termux
            i.putExtra("com.termux.RUN_COMMAND_SESSION_ACTION", "0")
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(i) else startService(i)
            status(e, argv, "Termux'a gönderildi (çıktı Termux oturumunda)")
        } catch (ex: Exception) {
            logError("termux run failed: $ex")
            status(e, argv, "HATA: ${ex.javaClass.simpleName} (Termux'ta allow-external-apps=true gerekli)")
        }
    }

    private fun status(e: Entry, argv: List<String>, s: String) {
        val h = try { JSONArray(historyFile.takeIf { it.exists() }?.readText() ?: "[]") } catch (x: Exception) { JSONArray() }
        h.put(JSONObject().put("t", SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date()))
            .put("kind", e.kind).put("id", e.id).put("status", s).put("cmd", argv.joinToString(" ")))
        historyFile.writeText(h.toString())
        AlertDialog.Builder(this).setMessage(s).setPositiveButton("Tamam", null).show()
    }

    private fun termuxInstalled() = try { packageManager.getPackageInfo("com.termux", 0); true } catch (e: Exception) { false }

    private fun historySummary(): String {
        val h = try { JSONArray(historyFile.takeIf { it.exists() }?.readText() ?: "[]") } catch (e: Exception) { JSONArray() }
        if (h.length() == 0) return "Henüz görev yok."
        return (h.length() - 1 downTo 0).joinToString("\n\n") {
            val o = h.getJSONObject(it); "${o.getString("t")}  ${o.getString("kind")}/${o.getString("id")}\n${o.getString("status")}"
        }
    }

    private fun report(): String {
        val errs = errorFile.takeIf { it.exists() }?.readText()?.takeLast(4000) ?: "(hata kaydı yok)"
        return "DURUM\n" +
            "ECC sürümü: ${catalog.optString("version")}\n" +
            "Katalog: ${catalog.getJSONArray("agents").length()} ajan / ${catalog.getJSONArray("commands").length()} komut / ${catalog.getJSONArray("skills").length()} skill\n" +
            "Cihaz ABI: ${Build.SUPPORTED_ABIS.joinToString()}  Android API ${Build.VERSION.SDK_INT}\n" +
            "Termux yüklü: ${termuxInstalled()}\n" +
            "RUN_COMMAND izni: ${checkSelfPermission(termuxPerm) == PackageManager.PERMISSION_GRANTED}\n\n" +
            "ÇALIŞAN: katalog görüntüleme/arama, Termux'a onaylı komut gönderme, geçmiş.\n" +
            "TERMUX GEREKTİRİR: ajan/skill/komut yürütme, hook'lar, hafıza MCP, orkestrasyon.\n" +
            "UYGULANMADI: ecc2 (Rust TUI) APK içinde yok.\n\nHATALAR\n$errs"
    }

    private fun showText(s: String) {
        content.addView(ScrollView(this).apply { addView(TextView(this@MainActivity).apply { text = s; setPadding(32, 16, 32, 16); setTextIsSelectable(true) }) })
    }

    private fun showSettings() {
        val cli = EditText(this).apply { setText(prefs.getString("cli", "claude -p")); hint = "AI CLI komutu" }
        val home = EditText(this).apply { setText(prefs.getString("eccHome", "~/ecc")); hint = "ECC dizini (Termux)" }
        val save = Button(this).apply { text = "Kaydet"; setOnClickListener {
            prefs.edit().putString("cli", cli.text.toString()).putString("eccHome", home.text.toString()).apply() } }
        content.addView(TextView(this).apply { text = "  API anahtarları bu uygulamada saklanmaz; AI aracının kendi ortamında (Termux) tanımlayın."; setPadding(16, 16, 16, 16) })
        content.addView(cli); content.addView(home); content.addView(save)
    }

    private fun logError(m: String) { try { errorFile.appendText("${Date()} $m\n") } catch (_: Exception) {} }
}
