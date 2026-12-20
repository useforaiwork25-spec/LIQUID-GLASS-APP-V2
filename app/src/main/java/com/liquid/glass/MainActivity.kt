package com.liquid.glass

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.*
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.*
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.*
import kotlin.math.roundToInt

class MainActivity : Activity() {

    data class RawApp(
        val label: String,
        val packageName: String,
        val originalIcon: Drawable
    )

    data class AppItem(
        val label: String,
        val packageName: String,
        val glassIcon: Bitmap
    )

    private lateinit var prefs: SharedPreferences
    private var rawApps: List<RawApp> = emptyList()
    private var displayedApps: List<AppItem> = emptyList()
    private lateinit var gridView: GridView
    private lateinit var adapter: AppAdapter
    private lateinit var searchBox: EditText
    private lateinit var clearBtn: TextView
    private lateinit var countLabel: TextView
    private lateinit var rootTint: View

    // Live customizable settings
    private var glassAlpha = 75       // 0 to 180
    private var borderAlpha = 230     // 40 to 255
    private var gridColumns = 4       // 3 to 6

    private val animInterpolator = OvershootInterpolator(1.08f)
    private val smoothDecel = DecelerateInterpolator(2.0f)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Edge-to-edge transparent status & navigation bars
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT

        // Load saved settings
        prefs = getSharedPreferences("liquid_glass_prefs", Context.MODE_PRIVATE)
        glassAlpha = prefs.getInt("glass_alpha", 75)
        borderAlpha = prefs.getInt("border_alpha", 230)
        gridColumns = prefs.getInt("grid_columns", 4)

        val root = FrameLayout(this)

        // Subtle ambient frosted gradient over live wallpaper
        rootTint = View(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(
                    Color.argb(115, 18, 28, 52),
                    Color.argb(85, 8, 12, 24),
                    Color.argb(110, 32, 18, 54)
                )
            )
            // Optional real blur for Android 12+ devices
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRenderEffect(
                    RenderEffect.createBlurEffect(18f, 18f, Shader.TileMode.CLAMP)
                )
            }
        }
        root.addView(rootTint, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))
        val mainLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(42), dp(14), dp(14))
        }

        // Top Bar: Glass Search Pill + Clear Button + Settings Button
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            alpha = 0f
            translationY = -dp(20).toFloat()
        }

        val searchContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = createGlassSurface(dp(26).toFloat(), 90, 175)
            setPadding(dp(16), dp(2), dp(10), dp(2))
        }

        searchBox = EditText(this).apply {
            hint = "Search Liquid Glass..."
            setHintTextColor(Color.argb(190, 255, 255, 255))
            setTextColor(Color.WHITE)
            background = null
            setPadding(dp(4), dp(11), dp(4), dp(11))
            isSingleLine = true
            textSize = 15f
        }
        searchContainer.addView(searchBox, LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        ))

        clearBtn = TextView(this).apply {
            text = "✕"
            textSize = 14f
            setTextColor(Color.argb(210, 255, 255, 255))
            gravity = Gravity.CENTER
            visibility = View.GONE
            setPadding(dp(10), dp(6), dp(10), dp(6))
            setOnClickListener {
                bounceView(it) { searchBox.setText("") }
            }
        }
        searchContainer.addView(clearBtn)

        topBar.addView(searchContainer, LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        ).apply { rightMargin = dp(10) })

        val settingsBtn = TextView(this).apply {
            text = "⚙"
            textSize = 20f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = createGlassSurface(dp(24).toFloat(), 95, 190)
            setOnClickListener {
                bounceView(it) { showGlassSettingsPopup() }
            }
        }
        topBar.addView(settingsBtn, LinearLayout.LayoutParams(dp(48), dp(48)))

        mainLayout.addView(topBar, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(8) })

        // Small App Count Pill Text
        countLabel = TextView(this).apply {
            text = "Loading apps..."
            textSize = 12f
            setTextColor(Color.argb(190, 255, 255, 255))
            setPadding(dp(6), 0, dp(6), dp(8))
        }
        mainLayout.addView(countLabel)

        // Main Liquid Glass Container wrapping the App Grid
        val glassGridCard = FrameLayout(this).apply {
            background = createGlassSurface(dp(28).toFloat(), 48, 125)
            setPadding(dp(8), dp(14), dp(8), dp(10))
            alpha = 0f
            translationY = dp(24).toFloat()
        }

        gridView = GridView(this).apply {
            numColumns = gridColumns
            verticalSpacing = dp(18)
            horizontalSpacing = dp(6)
            isVerticalScrollBarEnabled = false
            selector = ColorDrawable(Color.TRANSPARENT)
            clipToPadding = false
            setPadding(0, dp(4), 0, dp(18))
        }
        glassGridCard.addView(gridView, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))

        mainLayout.addView(glassGridCard, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        root.addView(mainLayout)
        setContentView(root)
        // Smooth entrance animation
        topBar.animate().alpha(1f).translationY(0f).setDuration(420).setInterpolator(smoothDecel).start()
        glassGridCard.animate().alpha(1f).translationY(0f).setDuration(520).setStartDelay(80).setInterpolator(smoothDecel).start()

        adapter = AppAdapter(emptyList())
        gridView.adapter = adapter

        // Load apps initially
        refreshInstalledApps()

        // Tap to launch with spring animation
        gridView.setOnItemClickListener { _, view, position, _ ->
            val pkg = adapter.getItem(position).packageName
            bounceView(view) {
                val launchIntent = packageManager.getLaunchIntentForPackage(pkg)
                if (launchIntent != null) {
                    startActivity(launchIntent)
                    overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
                }
            }
        }

        // Long-press to open App Info directly
        gridView.setOnItemLongClickListener { _, view, position, _ ->
            val pkg = adapter.getItem(position).packageName
            bounceView(view) {
                val infoIntent = Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = android.net.Uri.parse("package:$pkg")
                }
                startActivity(infoIntent)
            }
            true
        }

        // Live search filter
        searchBox.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val text = s?.toString() ?: ""
                clearBtn.visibility = if (text.isNotEmpty()) View.VISIBLE else View.GONE
                filterApps(text)
            }
            override fun afterTextChanged(s: Editable?) {}
        })
    }

    override fun onResume() {
        super.onResume()
        // Re-check newly installed or uninstalled apps
        if (rawApps.isNotEmpty()) {
            val currentCount = queryAppCount()
            if (currentCount != rawApps.size) {
                refreshInstalledApps()
            }
        }
    }

    private fun refreshInstalledApps() {
        rawApps = loadRawApps()
        rebuildGlassIcons()
    }

    private fun bounceView(view: View, onEnd: () -> Unit) {
        view.animate()
            .scaleX(0.90f)
            .scaleY(0.90f)
            .setDuration(85)
            .setInterpolator(smoothDecel)
            .withEndAction {
                view.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(135)
                    .setInterpolator(animInterpolator)
                    .withEndAction(onEnd)
                    .start()
            }
            .start()
    }

    private fun createGlassSurface(
        cornerRadiusPx: Float,
        bgTopAlpha: Int,
        borderTopAlpha: Int
    ): GradientDrawable {
        val bgBottomAlpha = (bgTopAlpha * 0.35f).roundToInt()
        return GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(
                Color.argb(bgTopAlpha, 255, 255, 255),
                Color.argb(bgBottomAlpha, 255, 255, 255)
            )
        ).apply {
            cornerRadius = cornerRadiusPx
            setStroke(dp(1), Color.argb(borderTopAlpha, 255, 255, 255))
        }
    }
    private fun showGlassSettingsPopup() {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = createGlassSurface(dp(26).toFloat(), 115, 210)
            setPadding(dp(24), dp(22), dp(24), dp(18))
            scaleX = 0.88f
            scaleY = 0.88f
            alpha = 0f
        }

        val title = TextView(this).apply {
            text = "Liquid Glass Settings"
            textSize = 18f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(Color.WHITE)
            setPadding(0, 0, 0, dp(16))
        }
        card.addView(title)

        // 1. Glass Transparency
        val glassLabel = TextView(this).apply {
            text = "Glass Transparency: $glassAlpha"
            textSize = 13.5f
            setTextColor(Color.argb(235, 255, 255, 255))
        }
        val glassSeek = SeekBar(this).apply {
            max = 180
            progress = glassAlpha
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    glassAlpha = progress
                    glassLabel.text = "Glass Transparency: $glassAlpha"
                    rebuildGlassIcons()
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {
                    prefs.edit().putInt("glass_alpha", glassAlpha).apply()
                }
            })
        }

        // 2. Border Shine
        val borderLabel = TextView(this).apply {
            text = "Border Shine: $borderAlpha"
            textSize = 13.5f
            setTextColor(Color.argb(235, 255, 255, 255))
            setPadding(0, dp(16), 0, 0)
        }
        val borderSeek = SeekBar(this).apply {
            max = 215
            progress = (borderAlpha - 40).coerceAtLeast(0)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    borderAlpha = 40 + progress
                    borderLabel.text = "Border Shine: $borderAlpha"
                    rebuildGlassIcons()
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {
                    prefs.edit().putInt("border_alpha", borderAlpha).apply()
                }
            })
        }

        // 3. Grid Columns
        val gridLabel = TextView(this).apply {
            text = "Grid Columns: $gridColumns"
            textSize = 13.5f
            setTextColor(Color.argb(235, 255, 255, 255))
            setPadding(0, dp(16), 0, 0)
        }
        val gridSeek = SeekBar(this).apply {
            max = 3
            progress = (gridColumns - 3).coerceIn(0, 3)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    gridColumns = 3 + progress
                    gridLabel.text = "Grid Columns: $gridColumns"
                    gridView.numColumns = gridColumns
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {
                    prefs.edit().putInt("grid_columns", gridColumns).apply()
                }
            })
        }

        // Done Glass Button
        val doneBtn = TextView(this).apply {
            text = "Done"
            textSize = 14.5f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = createGlassSurface(dp(20).toFloat(), 135, 225)
            setPadding(dp(24), dp(10), dp(24), dp(10))
            setOnClickListener {
                bounceView(it) {
                    card.animate()
                        .alpha(0f)
                        .scaleX(0.90f)
                        .scaleY(0.90f)
                        .setDuration(150)
                        .withEndAction { dialog.dismiss() }
                        .start()
                }
            }
        }

        card.addView(glassLabel)
        card.addView(glassSeek)
        card.addView(borderLabel)
        card.addView(borderSeek)
        card.addView(gridLabel)
        card.addView(gridSeek)
        card.addView(doneBtn, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(20) })

        dialog.setContentView(card)
        dialog.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.88f).roundToInt(),
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        dialog.show()

        card.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(220)
            .setInterpolator(animInterpolator)
            .start()
    }
    private fun queryAppCount(): Int {
        val intent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        return packageManager.queryIntentActivities(intent, 0)
            .count { it.activityInfo.packageName != packageName }
    }

    private fun loadRawApps(): List<RawApp> {
        val pm = packageManager
        val intent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        return pm.queryIntentActivities(intent, 0)
            .filter { it.activityInfo.packageName != packageName }
            .map { resolveInfo ->
                RawApp(
                    label = resolveInfo.loadLabel(pm).toString(),
                    packageName = resolveInfo.activityInfo.packageName,
                    originalIcon = resolveInfo.loadIcon(pm)
                )
            }
            .sortedBy { it.label.lowercase() }
    }

    private fun rebuildGlassIcons() {
        val sizePx = dp(64)
        displayedApps = rawApps.map { raw ->
            AppItem(
                label = raw.label,
                packageName = raw.packageName,
                glassIcon = createLiquidGlassIcon(raw.originalIcon, sizePx)
            )
        }
        filterApps(searchBox.text.toString())
    }

    private fun filterApps(queryRaw: String) {
        val query = queryRaw.trim().lowercase()
        val filtered = if (query.isEmpty()) displayedApps
        else displayedApps.filter { it.label.lowercase().contains(query) }
        adapter.updateList(filtered)
        countLabel.text = "${filtered.size} Liquid Glass apps • Long-press for App Info"
    }

    private fun createLiquidGlassIcon(originalIcon: Drawable, sizePx: Int): Bitmap {
        val output = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val radius = sizePx * 0.26f
        val rect = RectF(2f, 2f, sizePx - 2f, sizePx - 2f)

        // 1. Frosted Glass Base
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(glassAlpha, 255, 255, 255)
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(rect, radius, radius, bgPaint)

        // 2. Centered Original Icon
        val pad = (sizePx * 0.17f).toInt()
        originalIcon.setBounds(pad, pad, sizePx - pad, sizePx - pad)
        originalIcon.draw(canvas)

        // 3. Top Liquid Shine Reflection
        val shineAlphaTop = (borderAlpha * 0.65f).roundToInt().coerceIn(20, 225)
        val shineRect = RectF(4f, 4f, sizePx - 4f, sizePx * 0.45f)
        val shinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, 0f, sizePx * 0.45f,
                Color.argb(shineAlphaTop, 255, 255, 255),
                Color.argb(8, 255, 255, 255),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(shineRect, radius, radius, shinePaint)

        // 4. Specular Diagonal Glass Border
        val midAlpha = (borderAlpha * 0.16f).roundToInt()
        val endAlpha = (borderAlpha * 0.72f).roundToInt()
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            shader = LinearGradient(
                0f, 0f, sizePx.toFloat(), sizePx.toFloat(),
                intArrayOf(
                    Color.argb(borderAlpha, 255, 255, 255),
                    Color.argb(midAlpha, 255, 255, 255),
                    Color.argb(endAlpha, 255, 255, 255)
                ),
                null,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(rect, radius, radius, borderPaint)

        return output
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

    inner class AppAdapter(private var list: List<AppItem>) : BaseAdapter() {
        fun updateList(newList: List<AppItem>) {
            list = newList
            notifyDataSetChanged()
        }

        override fun getCount(): Int = list.size
        override fun getItem(position: Int): AppItem = list[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val holder: ViewHolder
            val view: View

            if (convertView == null) {
                val container = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    setPadding(dp(4), dp(4), dp(4), dp(4))
                }
                val iconView = ImageView(this@MainActivity).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(64), dp(64))
                }
                val labelView = TextView(this@MainActivity).apply {
                    setTextColor(Color.WHITE)
                    textSize = 11.5f
                    gravity = Gravity.CENTER
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    setShadowLayer(4f, 0f, 1f, Color.BLACK)
                    setPadding(0, dp(6), 0, 0)
                }
                container.addView(iconView)
                container.addView(labelView)
                holder = ViewHolder(iconView, labelView)
                container.tag = holder
                view = container
            } else {
                view = convertView
                holder = convertView.tag as ViewHolder
            }

            val item = list[position]
            holder.icon.setImageBitmap(item.glassIcon)
            holder.label.text = item.label

            return view
        }
    }

    class ViewHolder(val icon: ImageView, val label: TextView)
}
