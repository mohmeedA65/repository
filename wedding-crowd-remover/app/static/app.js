/* Wedding Crowd Remover AI Studio — Frontend Controller */

const state = {
  inputFolder: "",
  outputFolder: "",
  files: [],
  refPaths: [],
  batchRunning: false,
  batchPollTimer: null,
  doneMap: new Map(), // input_path -> result obj
  activeCompare: null, // { input_path, output_path, name }

  // Inspector state
  activeTab: "batch",
  inspectPath: null,
  inspectImage: null,
  inspectPeople: [],
  inspectScale: 1,
  tool: "toggle", // toggle | brush_remove | brush_keep
  drawing: false,
  lastBrushPt: null,
  lastSingleResult: null,
};

// Offscreen canvases to keep manual remove/keep brush strokes completely separate
const removeBrushOffscreen = document.createElement("canvas");
const keepBrushOffscreen = document.createElement("canvas");

const $ = (id) => document.getElementById(id);

function showToast(msg, duration = 3400) {
  const t = $("toast");
  t.textContent = msg;
  t.hidden = false;
  clearTimeout(showToast._timer);
  showToast._timer = setTimeout(() => {
    t.hidden = true;
  }, duration);
}

function imgUrl(path, maxDim = 1600, bust = false) {
  let u = `/api/image?path=${encodeURIComponent(path)}&max_dim=${maxDim}`;
  if (bust) u += `&t=${Date.now()}`;
  return u;
}

function getConfig() {
  return {
    mode: $("selMode").value,
    detector_model: $("selDetector").value,
    detect_imgsz: 1280,
    conf_threshold: 0.22,
    refine_edges_sam2: $("chkSam2").checked,
    mask_expand: parseFloat($("rngExpand").value),
    protect_margin: parseInt($("rngProtect").value, 10),
    remove_shadows: $("chkShadows").checked,
    max_crop_size: parseInt($("selCropSize").value, 10),
    two_pass: $("chkTwoPass").checked,
    match_grain: $("chkGrain").checked,
    face_threshold: 0.35,
    jpeg_quality: parseInt($("rngJpeg").value, 10),
    preserve_original_format: $("chkPreserveFmt").checked,
  };
}

function formatDuration(sec) {
  if (!sec || sec <= 0) return "";
  const s = Math.round(sec);
  if (s < 60) return `${s} ثانية`;
  const m = Math.floor(s / 60);
  const r = s % 60;
  return `${m} د ${r} ث`;
}

// ---------------------------------------------------------------------------
// System & Initialization
// ---------------------------------------------------------------------------

async function loadSystemInfo() {
  try {
    const res = await fetch("/api/system");
    const info = await res.json();
    const badge = $("gpuBadge");
    if (info.cuda_available) {
      badge.className = "gpu-badge";
      badge.textContent = `⚡ ${info.gpu_name} • ${info.vram_total_gb} GB VRAM • CUDA نشط`;
    } else {
      badge.className = "gpu-badge cpu";
      badge.textContent = `⚠️ وضع المعالج CPU (CUDA غير مفعل)`;
    }
  } catch (err) {
    $("gpuBadge").textContent = "تعذر الاتصال بالسيرفر المحلي";
  }
}

// ---------------------------------------------------------------------------
// Folder & Reference Photo Selection
// ---------------------------------------------------------------------------

async function scanFolder(folderPath) {
  if (!folderPath || !folderPath.trim()) return;
  try {
    const res = await fetch("/api/folder/scan", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        folder_path: folderPath.trim(),
        include_subfolders: $("chkSubfolders").checked,
      }),
    });
    const data = await res.json();
    if (!res.ok) {
      showToast(data.detail || "تعذر قراءة الفولدر");
      return;
    }

    state.inputFolder = data.folder;
    state.files = data.files || [];
    $("inputFolder").value = data.folder;

    if (!state.outputFolder || state.outputFolder === state._lastSuggestedOutput) {
      state.outputFolder = data.suggested_output;
      $("outputFolder").value = data.suggested_output;
    }
    state._lastSuggestedOutput = data.suggested_output;

    $("folderSummary").textContent =
      state.files.length > 0
        ? `تم العثور على ${state.files.length} صورة جاهزة للمعالجة`
        : "لا توجد صور مدعومة داخل هذا الفولدر";

    $("btnStartBatch").disabled = state.files.length === 0 || state.batchRunning;
    $("btnStartBatchTop").disabled = state.files.length === 0 || state.batchRunning;
    $("btnOpenOutput").disabled = !state.outputFolder;
    renderFilmstrip();
  } catch (err) {
    showToast("حدث خطأ أثناء فحص الفولدر");
  }
}

async function pickInputFolder() {
  try {
    const res = await fetch("/api/pick/folder?title=" + encodeURIComponent("اختر فولدر صور الزفاف"));
    const data = await res.json();
    if (data.path) {
      await scanFolder(data.path);
    }
  } catch (err) {
    showToast("تعذر فتح نافذة اختيار الفولدر");
  }
}

async function pickOutputFolder() {
  try {
    const res = await fetch("/api/pick/folder?title=" + encodeURIComponent("اختر فولدر حفظ الصور المعالجة"));
    const data = await res.json();
    if (data.path) {
      state.outputFolder = data.path;
      $("outputFolder").value = data.path;
      $("btnOpenOutput").disabled = false;
    }
  } catch (err) {
    showToast("تعذر فتح نافذة اختيار فولدر الحفظ");
  }
}

async function pickReferencePhotos() {
  try {
    const res = await fetch("/api/pick/images?title=" + encodeURIComponent("اختر صورة العريس والعروسة"));
    const data = await res.json();
    if (!data.paths || data.paths.length === 0) return;

    $("refStatus").textContent = "جاري تحليل وجوه العرسان من صور المرجع...";
    const r2 = await fetch("/api/references", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ image_paths: data.paths }),
    });
    const info = await r2.json();
    if (!r2.ok) {
      showToast(info.detail || "تعذر قراءة صور المرجع");
      $("refStatus").textContent = "فشل تحليل صور المرجع";
      return;
    }

    state.refPaths = data.paths;
    $("btnClearRefs").hidden = false;
    $("refStatus").textContent =
      info.count > 0
        ? `✓ تم تسجيل ${info.count} وجه مرجعي للعرسان من ${data.paths.length} صورة`
        : "⚠️ لم يُعثر على وجوه واضحة في الصور المختارة — جرّب صورة أقرب للوجه";

    const thumbs = $("refThumbs");
    thumbs.innerHTML = "";
    for (const p of data.paths) {
      const img = document.createElement("img");
      img.className = "ref-thumb";
      img.src = imgUrl(p, 240);
      img.title = p;
      thumbs.appendChild(img);
    }
  } catch (err) {
    showToast("خطأ أثناء تحميل صور المرجع");
  }
}

async function clearReferencePhotos() {
  await fetch("/api/references", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ image_paths: [] }),
  });
  state.refPaths = [];
  $("refThumbs").innerHTML = "";
  $("btnClearRefs").hidden = true;
  $("refStatus").textContent = "تم مسح صور المرجع — يعمل الآن بالوضع التلقائي الذكي";
}

// ---------------------------------------------------------------------------
// Tabs & Filmstrip
// ---------------------------------------------------------------------------

function switchTab(tabName) {
  state.activeTab = tabName;
  document.querySelectorAll(".tab-btn").forEach((b) => {
    b.classList.toggle("active", b.dataset.tab === tabName);
  });
  $("tabBatch").classList.toggle("active", tabName === "batch");
  $("tabInspector").classList.toggle("active", tabName === "inspector");
  if (tabName === "inspector" && state.inspectImage) {
    requestAnimationFrame(() => layoutInspectorCanvases());
  }
}

function renderFilmstrip() {
  const strip = $("filmstrip");
  strip.innerHTML = "";
  $("filmstripCount").textContent = `${state.files.length} صورة`;

  for (const f of state.files) {
    const card = document.createElement("div");
    card.className = "thumb-card";
    if (state.inspectPath === f.path) card.classList.add("active");
    if (state.doneMap.has(f.path)) card.classList.add("done");
    card.dataset.path = f.path;
    card.title = `${f.name} (${f.size_mb} MB)`;

    const img = document.createElement("img");
    img.loading = "lazy";
    img.src = imgUrl(f.path, 220);

    const lbl = document.createElement("div");
    lbl.className = "thumb-label";
    lbl.textContent = f.name;

    card.appendChild(img);
    card.appendChild(lbl);
    card.addEventListener("click", () => {
      switchTab("inspector");
      openInInspector(f.path);
    });
    strip.appendChild(card);
  }
}

function updateFilmstripActiveState() {
  document.querySelectorAll(".thumb-card").forEach((el) => {
    const p = el.dataset.path;
    el.classList.toggle("active", p === state.inspectPath);
    el.classList.toggle("done", state.doneMap.has(p));
  });
}

// ---------------------------------------------------------------------------
// Before / After Comparison Slider
// ---------------------------------------------------------------------------

function updateCompareSlider(val) {
  const pct = Math.max(0, Math.min(100, Number(val)));
  $("beforeClip").style.clipPath = `inset(0 ${100 - pct}% 0 0)`;
  $("compareDivider").style.left = `${pct}%`;
}

function showComparison(inputPath, outputPath, labelName) {
  if (!inputPath || !outputPath) return;
  state.activeCompare = { input_path: inputPath, output_path: outputPath, name: labelName };
  $("compareEmpty").hidden = true;
  $("compareBox").hidden = false;
  $("btnEditSelected").hidden = false;
  $("btnOpenFullImg").hidden = false;
  $("compareTitle").textContent = `مقارنة قبل / بعد — ${labelName}`;
  $("imgBefore").src = imgUrl(inputPath, 1600);
  $("imgAfter").src = imgUrl(outputPath, 1600, true);
  $("compareSlider").value = 50;
  updateCompareSlider(50);
}

// ---------------------------------------------------------------------------
// Batch Processing
// ---------------------------------------------------------------------------

async function startBatch() {
  const inDir = $("inputFolder").value.trim();
  const outDir = $("outputFolder").value.trim();
  if (!inDir || !outDir) {
    showToast("اختر فولدر الصور وفولدر الحفظ أولاً");
    return;
  }
  state.inputFolder = inDir;
  state.outputFolder = outDir;

  try {
    $("btnStartBatch").disabled = true;
    $("btnStartBatchTop").disabled = true;
    const res = await fetch("/api/batch/start", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        input_folder: inDir,
        output_folder: outDir,
        include_subfolders: $("chkSubfolders").checked,
        skip_existing: $("chkSkipExisting").checked,
        config: getConfig(),
      }),
    });
    const data = await res.json();
    if (!res.ok) {
      showToast(data.detail || "تعذر بدء المعالجة");
      $("btnStartBatch").disabled = false;
      $("btnStartBatchTop").disabled = false;
      return;
    }

    state.batchRunning = true;
    $("btnStartBatch").hidden = true;
    $("btnStartBatchTop").hidden = true;
    $("btnStopBatch").hidden = false;
    $("btnOpenOutput").disabled = false;
    switchTab("batch");
    startBatchPolling();
  } catch (err) {
    showToast("حدث خطأ أثناء بدء المعالجة");
    $("btnStartBatch").disabled = false;
    $("btnStartBatchTop").disabled = false;
  }
}

async function stopBatch() {
  await fetch("/api/batch/stop", { method: "POST" });
  showToast("جاري الإيقاف بعد انتهاء الصورة الحالية...");
}

function startBatchPolling() {
  clearInterval(state.batchPollTimer);
  pollBatchStatus();
  state.batchPollTimer = setInterval(pollBatchStatus, 900);
}

let _lastRenderedResultsCount = -1;
let _lastPreviewOut = "";

async function pollBatchStatus() {
  try {
    const res = await fetch("/api/batch/status");
    const st = await res.json();

    $("batchStatusText").textContent = st.status_message || "جاهز";
    const pct = st.total > 0 ? Math.round((st.completed / st.total) * 100) : 0;
    $("batchProgressFill").style.width = `${pct}%`;

    const parts = [];
    if (st.total > 0) parts.push(`${st.completed} / ${st.total} (${pct}%)`);
    if (st.avg_seconds > 0) parts.push(`السرعة: ${st.avg_seconds} ث/صورة`);
    if (st.running && st.eta_seconds > 0) parts.push(`متبقي: ${formatDuration(st.eta_seconds)}`);
    $("batchMetrics").textContent = parts.join("  •  ");

    if (st.results && st.results.length !== _lastRenderedResultsCount) {
      _lastRenderedResultsCount = st.results.length;
      renderResultsList(st.results);
      for (const item of st.results) {
        if (item.status !== "error" && item.output_path) {
          state.doneMap.set(item.input_path, item);
        }
      }
      updateFilmstripActiveState();
    }

    if (st.last_preview_output && st.last_preview_output !== _lastPreviewOut) {
      _lastPreviewOut = st.last_preview_output;
      const fname = st.last_preview_input.split(/[\\/]/).pop();
      showComparison(st.last_preview_input, st.last_preview_output, fname);
    }

    if (!st.running && state.batchRunning) {
      state.batchRunning = false;
      clearInterval(state.batchPollTimer);
      $("btnStartBatch").hidden = false;
      $("btnStartBatch").disabled = state.files.length === 0;
      $("btnStartBatchTop").hidden = false;
      $("btnStartBatchTop").disabled = state.files.length === 0;
      $("btnStopBatch").hidden = true;
      showToast("انتهت المعالجة الجماعية! يمكنك فتح فولدر النتايج الآن.", 4500);
    }
  } catch (err) {
    // ignore transient poll glitch
  }
}

function renderResultsList(results) {
  const list = $("resultsList");
  $("resultsCountBadge").textContent = String(results.length);
  if (!results.length) {
    list.innerHTML = `<div class="muted-center">لم تبدأ المعالجة بعد</div>`;
    return;
  }

  list.innerHTML = "";
  // Show newest first so photographer sees latest immediately
  for (let i = results.length - 1; i >= 0; i--) {
    const r = results[i];
    const row = document.createElement("div");
    row.className = "result-item";
    if (state.activeCompare && state.activeCompare.input_path === r.input_path) {
      row.classList.add("selected");
    }

    const left = document.createElement("div");
    left.style.minWidth = "0";
    const nameEl = document.createElement("div");
    nameEl.className = "result-name";
    nameEl.textContent = r.name;

    const subEl = document.createElement("div");
    subEl.className = "result-sub";
    if (r.status === "error") {
      subEl.textContent = r.error || "خطأ غير معروف";
    } else if (r.status === "skipped") {
      subEl.textContent = "موجودة مسبقاً (تم التخطي)";
    } else {
      subEl.textContent = `حُفظ ${r.kept_people} • مُسح ${r.removed_people} • ${r.seconds} ث`;
    }

    left.appendChild(nameEl);
    left.appendChild(subEl);

    const badge = document.createElement("span");
    badge.className = "badge-status ";
    if (r.status === "cleaned") {
      badge.className += "badge-cleaned";
      badge.textContent = `مُسح ${r.removed_people}`;
    } else if (r.status === "already_clean" || r.status === "skipped") {
      badge.className += "badge-clean";
      badge.textContent = r.status === "skipped" ? "متخطى" : "نظيفة أصلاً";
    } else {
      badge.className += "badge-error";
      badge.textContent = "خطأ";
    }

    row.appendChild(left);
    row.appendChild(badge);
    row.addEventListener("click", () => {
      if (r.output_path) {
        showComparison(r.input_path, r.output_path, r.name);
        document.querySelectorAll(".result-item").forEach((el) => el.classList.remove("selected"));
        row.classList.add("selected");
      }
    });
    list.appendChild(row);
  }
}

// ---------------------------------------------------------------------------
// Interactive Inspector (Click-to-Toggle + Manual Remove/Keep Brush)
// ---------------------------------------------------------------------------

function setInspectorLoading(show, text = "جاري تحليل الأشخاص...") {
  $("inspectorSpinner").hidden = !show;
  $("inspectorSpinnerText").textContent = text;
}

async function openInInspector(imagePath) {
  state.inspectPath = imagePath;
  state.inspectPeople = [];
  state.lastSingleResult = null;
  $("singleResultModal").hidden = true;
  $("inspectorEmpty").hidden = true;
  $("inspectorCanvasWrap").hidden = false;
  $("btnReanalyze").disabled = true;
  $("btnProcessSingle").disabled = true;
  updateFilmstripActiveState();

  setInspectorLoading(true, "جاري تحميل الصورة وتحليل الأشخاص...");

  try {
    const img = await new Promise((resolve, reject) => {
      const i = new Image();
      i.onload = () => resolve(i);
      i.onerror = reject;
      i.src = imgUrl(imagePath, 1800);
    });
    state.inspectImage = img;
    clearBrushMasks(img.naturalWidth, img.naturalHeight);
    layoutInspectorCanvases();

    await runAnalyzeOnCurrent();
  } catch (err) {
    setInspectorLoading(false);
    showToast("تعذر تحميل الصورة للمعاينة");
  }
}

async function runAnalyzeOnCurrent() {
  if (!state.inspectPath) return;
  setInspectorLoading(true, "الذكاء الاصطناعي يحدد العرسان والناس في الخلفية...");
  try {
    const res = await fetch("/api/analyze", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        image_path: state.inspectPath,
        config: getConfig(),
      }),
    });
    const data = await res.json();
    if (!res.ok) {
      throw new Error(data.detail || "فشل التحليل");
    }
    state.inspectPeople = data.people || [];
    drawInspectorOverlay();
    updateInspectorFooter(data.width, data.height, data.detect_seconds);
    $("btnReanalyze").disabled = false;
    $("btnProcessSingle").disabled = false;
  } catch (err) {
    showToast(err.message || "خطأ في تحليل الصورة");
  } finally {
    setInspectorLoading(false);
  }
}

function clearBrushMasks(w, h) {
  removeBrushOffscreen.width = w;
  removeBrushOffscreen.height = h;
  keepBrushOffscreen.width = w;
  keepBrushOffscreen.height = h;
  removeBrushOffscreen.getContext("2d").clearRect(0, 0, w, h);
  keepBrushOffscreen.getContext("2d").clearRect(0, 0, w, h);
  redrawBrushDisplay();
}

function layoutInspectorCanvases() {
  if (!state.inspectImage) return;
  const stage = document.querySelector(".inspector-stage");
  const maxW = Math.max(200, stage.clientWidth - 24);
  const maxH = Math.max(200, stage.clientHeight - 24);

  const iw = state.inspectImage.naturalWidth;
  const ih = state.inspectImage.naturalHeight;
  const scale = Math.min(maxW / iw, maxH / ih, 1.0);
  state.inspectScale = scale;

  const dw = Math.max(1, Math.round(iw * scale));
  const dh = Math.max(1, Math.round(ih * scale));

  for (const id of ["baseCanvas", "overlayCanvas", "brushCanvas"]) {
    const c = $(id);
    c.width = dw;
    c.height = dh;
    c.style.width = `${dw}px`;
    c.style.height = `${dh}px`;
  }

  const baseCtx = $("baseCanvas").getContext("2d");
  baseCtx.drawImage(state.inspectImage, 0, 0, dw, dh);
  drawInspectorOverlay();
  redrawBrushDisplay();
}

function drawInspectorOverlay() {
  const c = $("overlayCanvas");
  const ctx = c.getContext("2d");
  ctx.clearRect(0, 0, c.width, c.height);

  const w = c.width;
  const h = c.height;

  for (const p of state.inspectPeople) {
    const isKeep = p.keep;
    const fillCol = isKeep ? "rgba(34, 197, 94, 0.24)" : "rgba(239, 68, 68, 0.34)";
    const strokeCol = isKeep ? "#22c55e" : "#ef4444";

    if (p.polygon_norm && p.polygon_norm.length >= 3) {
      ctx.beginPath();
      p.polygon_norm.forEach(([nx, ny], idx) => {
        const x = nx * w;
        const y = ny * h;
        if (idx === 0) ctx.moveTo(x, y);
        else ctx.lineTo(x, y);
      });
      ctx.closePath();
      ctx.fillStyle = fillCol;
      ctx.fill();
      ctx.lineWidth = 2;
      ctx.strokeStyle = strokeCol;
      ctx.stroke();
    } else {
      const [x1, y1, x2, y2] = p.bbox_norm;
      ctx.fillStyle = fillCol;
      ctx.fillRect(x1 * w, y1 * h, (x2 - x1) * w, (y2 - y1) * h);
      ctx.lineWidth = 2;
      ctx.strokeStyle = strokeCol;
      ctx.strokeRect(x1 * w, y1 * h, (x2 - x1) * w, (y2 - y1) * h);
    }

    // Label pill at top of person
    const [bx1, by1, bx2] = p.bbox_norm;
    const lx = ((bx1 + bx2) / 2) * w;
    const ly = Math.max(16, by1 * h - 6);
    const label = isKeep ? "✓ محمي" : "✕ مسح";
    ctx.font = "bold 12px Segoe UI, Tahoma, sans-serif";
    const tw = ctx.measureText(label).width + 14;
    ctx.fillStyle = isKeep ? "rgba(22, 163, 74, 0.92)" : "rgba(220, 38, 38, 0.92)";
    ctx.beginPath();
    ctx.roundRect(lx - tw / 2, ly - 15, tw, 20, 6);
    ctx.fill();
    ctx.fillStyle = "#fff";
    ctx.textAlign = "center";
    ctx.textBaseline = "middle";
    ctx.fillText(label, lx, ly - 5);
  }
}

function redrawBrushDisplay() {
  const c = $("brushCanvas");
  const ctx = c.getContext("2d");
  ctx.clearRect(0, 0, c.width, c.height);
  if (removeBrushOffscreen.width > 0) {
    ctx.save();
    ctx.globalAlpha = 0.55;
    ctx.drawImage(removeBrushOffscreen, 0, 0, c.width, c.height);
    ctx.drawImage(keepBrushOffscreen, 0, 0, c.width, c.height);
    ctx.restore();
  }
}

function updateInspectorFooter(origW, origH, sec) {
  const kept = state.inspectPeople.filter((p) => p.keep).length;
  const rem = state.inspectPeople.length - kept;
  const fname = state.inspectPath ? state.inspectPath.split(/[\\/]/).pop() : "";
  const dimTxt = origW && origH ? ` • الدقة الأصلية: ${origW}×${origH}px` : "";
  const timeTxt = sec ? ` • زمن التحليل: ${sec}ث` : "";
  $("inspectorStatusBar").textContent =
    `${fname}${dimTxt} • إجمالي الأشخاص: ${state.inspectPeople.length} (محمي أخضر: ${kept} | سيتم مسحه أحمر: ${rem})${timeTxt} — اضغط على أي شخص لتبديل حالته`;
}

function pointInPolygon(px, py, poly) {
  let inside = false;
  for (let i = 0, j = poly.length - 1; i < poly.length; j = i++) {
    const xi = poly[i][0], yi = poly[i][1];
    const xj = poly[j][0], yj = poly[j][1];
    const intersect = (yi > py) !== (yj > py) && px < ((xj - xi) * (py - yi)) / (yj - yi + 1e-9) + xi;
    if (intersect) inside = !inside;
  }
  return inside;
}

function handleCanvasClickToggle(nx, ny) {
  if (!state.inspectPeople.length) return;
  // Prefer exact polygon hits, picking smallest area person when overlapping
  let hits = state.inspectPeople.filter(
    (p) => p.polygon_norm && p.polygon_norm.length >= 3 && pointInPolygon(nx, ny, p.polygon_norm)
  );
  if (!hits.length) {
    hits = state.inspectPeople.filter((p) => {
      const [x1, y1, x2, y2] = p.bbox_norm;
      return nx >= x1 && nx <= x2 && ny >= y1 && ny <= y2;
    });
  }
  if (!hits.length) return;

  hits.sort((a, b) => {
    const areaA = (a.bbox_norm[2] - a.bbox_norm[0]) * (a.bbox_norm[3] - a.bbox_norm[1]);
    const areaB = (b.bbox_norm[2] - b.bbox_norm[0]) * (b.bbox_norm[3] - b.bbox_norm[1]);
    return areaA - areaB;
  });

  const target = hits[0];
  target.keep = !target.keep;
  drawInspectorOverlay();
  updateInspectorFooter();
}

function paintBrushStroke(x0, y0, x1, y1) {
  const isRem = state.tool === "brush_remove";
  const targetCanvas = isRem ? removeBrushOffscreen : keepBrushOffscreen;
  const otherCanvas = isRem ? keepBrushOffscreen : removeBrushOffscreen;
  const color = isRem ? "rgba(239, 68, 68, 1)" : "rgba(34, 197, 94, 1)";
  const radiusOrig = parseInt($("rngBrush").value, 10) / Math.max(state.inspectScale, 0.1);

  const ctx = targetCanvas.getContext("2d");
  ctx.lineCap = "round";
  ctx.lineJoin = "round";
  ctx.strokeStyle = color;
  ctx.lineWidth = radiusOrig;
  ctx.beginPath();
  ctx.moveTo(x0, y0);
  ctx.lineTo(x1, y1);
  ctx.stroke();

  // Erase conflicting stroke from opposite brush canvas
  const octx = otherCanvas.getContext("2d");
  octx.save();
  octx.globalCompositeOperation = "destination-out";
  octx.lineCap = "round";
  octx.lineJoin = "round";
  octx.lineWidth = radiusOrig;
  octx.beginPath();
  octx.moveTo(x0, y0);
  octx.lineTo(x1, y1);
  octx.stroke();
  octx.restore();

  redrawBrushDisplay();
}

function canvasHasNonZeroAlpha(canvas) {
  if (!canvas.width || !canvas.height) return false;
  const data = canvas.getContext("2d").getImageData(0, 0, canvas.width, canvas.height).data;
  for (let i = 3; i < data.length; i += 4) {
    if (data[i] > 20) return true;
  }
  return false;
}

async function processSingleCurrent() {
  if (!state.inspectPath) return;
  const outDir = $("outputFolder").value.trim() || state.outputFolder;
  if (!outDir) {
    showToast("اختر فولدر الحفظ أولاً من القائمة اليمنى");
    return;
  }
  state.outputFolder = outDir;

  setInspectorLoading(true, "جاري مسح الأشخاص وبناء الخلفية بجودة 100%...");
  $("btnProcessSingle").disabled = true;

  try {
    const keepIds = state.inspectPeople.filter((p) => p.keep).map((p) => p.person_id);
    const extraRem = canvasHasNonZeroAlpha(removeBrushOffscreen)
      ? removeBrushOffscreen.toDataURL("image/png")
      : null;
    const extraKeep = canvasHasNonZeroAlpha(keepBrushOffscreen)
      ? keepBrushOffscreen.toDataURL("image/png")
      : null;

    const res = await fetch("/api/process_single", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        image_path: state.inspectPath,
        output_folder: outDir,
        config: getConfig(),
        keep_ids: keepIds,
        extra_remove_b64: extraRem,
        extra_keep_b64: extraKeep,
      }),
    });
    const data = await res.json();
    if (!res.ok) {
      throw new Error(data.detail || "فشلت المعالجة");
    }

    state.lastSingleResult = data;
    state.doneMap.set(data.input_path, {
      name: data.input_path.split(/[\\/]/).pop(),
      input_path: data.input_path,
      output_path: data.saved_path,
      status: data.modified ? "cleaned" : "already_clean",
      kept_people: data.kept_people,
      removed_people: data.removed_people,
      seconds: data.seconds,
    });
    updateFilmstripActiveState();
    $("btnOpenOutput").disabled = false;

    $("singleResultInfo").textContent =
      `✓ تم الحفظ بجودة ${data.width}×${data.height}px في ${data.seconds} ثانية (مُسح ${data.removed_people} شخص)`;
    $("singleResultModal").hidden = false;
  } catch (err) {
    showToast(err.message || "حدث خطأ أثناء المسح");
  } finally {
    setInspectorLoading(false);
    $("btnProcessSingle").disabled = false;
  }
}

// ---------------------------------------------------------------------------
// Event Wiring
// ---------------------------------------------------------------------------

function initEvents() {
  $("btnPickInput").addEventListener("click", pickInputFolder);
  $("btnPickOutput").addEventListener("click", pickOutputFolder);
  $("btnPickRefs").addEventListener("click", pickReferencePhotos);
  $("btnClearRefs").addEventListener("click", clearReferencePhotos);

  $("inputFolder").addEventListener("change", () => scanFolder($("inputFolder").value));
  $("chkSubfolders").addEventListener("change", () => {
    if ($("inputFolder").value.trim()) scanFolder($("inputFolder").value);
  });

  $("btnOpenOutput").addEventListener("click", async () => {
    const p = $("outputFolder").value.trim() || state.outputFolder;
    if (!p) return;
    const res = await fetch("/api/open_folder", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ folder_path: p }),
    });
    if (!res.ok) {
      showToast("فولدر النتايج لم يُنشأ بعد — اضغط على زر «ابدأ مسح كل الصور» أولاً!", 4000);
    }
  });

  // Sliders labels
  $("rngExpand").addEventListener("input", () => {
    $("valExpand").textContent = `${$("rngExpand").value}%`;
  });
  $("rngProtect").addEventListener("input", () => {
    $("valProtect").textContent = `${$("rngProtect").value} px`;
  });
  $("rngJpeg").addEventListener("input", () => {
    $("valJpeg").textContent = $("rngJpeg").value;
  });

  // Re-classify immediately if user switches protection mode while inspecting a photo
  $("selMode").addEventListener("change", () => {
    if (state.activeTab === "inspector" && state.inspectPath) {
      runAnalyzeOnCurrent();
    }
  });

  // Batch controls
  $("btnStartBatch").addEventListener("click", startBatch);
  $("btnStartBatchTop").addEventListener("click", startBatch);
  $("btnStopBatch").addEventListener("click", stopBatch);

  // Tabs
  document.querySelectorAll(".tab-btn").forEach((btn) => {
    btn.addEventListener("click", () => switchTab(btn.dataset.tab));
  });

  // Compare slider
  $("compareSlider").addEventListener("input", (e) => updateCompareSlider(e.target.value));
  $("btnOpenFullImg").addEventListener("click", async () => {
    if (state.activeCompare && state.activeCompare.output_path) {
      await fetch("/api/open_folder", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ folder_path: state.activeCompare.output_path }),
      });
    }
  });
  $("btnEditSelected").addEventListener("click", () => {
    if (state.activeCompare && state.activeCompare.input_path) {
      switchTab("inspector");
      openInInspector(state.activeCompare.input_path);
    }
  });

  // Inspector tools
  document.querySelectorAll(".tool-btn").forEach((btn) => {
    btn.addEventListener("click", () => {
      state.tool = btn.dataset.tool;
      document.querySelectorAll(".tool-btn").forEach((b) => b.classList.remove("active"));
      btn.classList.add("active");
      $("brushCanvas").style.cursor = state.tool === "toggle" ? "pointer" : "crosshair";
    });
  });

  $("btnClearBrush").addEventListener("click", () => {
    if (state.inspectImage) {
      clearBrushMasks(state.inspectImage.naturalWidth, state.inspectImage.naturalHeight);
    }
  });

  $("btnReanalyze").addEventListener("click", runAnalyzeOnCurrent);
  $("btnProcessSingle").addEventListener("click", processSingleCurrent);

  $("btnViewSingleCompare").addEventListener("click", () => {
    if (state.lastSingleResult) {
      const r = state.lastSingleResult;
      const fname = r.input_path.split(/[\\/]/).pop();
      showComparison(r.input_path, r.saved_path, fname);
      switchTab("batch");
    }
  });
  $("btnDismissSingle").addEventListener("click", () => {
    $("singleResultModal").hidden = true;
  });

  // Canvas interactions (Click-to-Toggle & Brush Painting)
  const bc = $("brushCanvas");
  const getCoords = (e) => {
    const rect = bc.getBoundingClientRect();
    const cx = e.clientX - rect.left;
    const cy = e.clientY - rect.top;
    return {
      nx: cx / rect.width,
      ny: cy / rect.height,
      ox: (cx / rect.width) * removeBrushOffscreen.width,
      oy: (cy / rect.height) * removeBrushOffscreen.height,
    };
  };

  bc.addEventListener("pointerdown", (e) => {
    if (!state.inspectImage) return;
    const pt = getCoords(e);
    if (state.tool === "toggle") {
      handleCanvasClickToggle(pt.nx, pt.ny);
      return;
    }
    bc.setPointerCapture(e.pointerId);
    state.drawing = true;
    state.lastBrushPt = pt;
    paintBrushStroke(pt.ox, pt.oy, pt.ox + 0.1, pt.oy + 0.1);
  });

  bc.addEventListener("pointermove", (e) => {
    if (!state.drawing || state.tool === "toggle") return;
    const pt = getCoords(e);
    if (state.lastBrushPt) {
      paintBrushStroke(state.lastBrushPt.ox, state.lastBrushPt.oy, pt.ox, pt.oy);
    }
    state.lastBrushPt = pt;
  });

  const endDraw = () => {
    state.drawing = false;
    state.lastBrushPt = null;
  };
  bc.addEventListener("pointerup", endDraw);
  bc.addEventListener("pointercancel", endDraw);

  window.addEventListener("resize", () => {
    if (state.activeTab === "inspector" && state.inspectImage) {
      layoutInspectorCanvases();
    }
  });

  // Lightroom-style keyboard shortcuts inside Inspector (Left/Right arrows, 1/2/3 tools)
  window.addEventListener("keydown", (e) => {
    if (state.activeTab !== "inspector" || !state.files.length) return;
    if (e.target && ["INPUT", "SELECT", "TEXTAREA"].includes(e.target.tagName)) return;

    if (e.key === "ArrowLeft" || e.key === "ArrowRight") {
      const idx = state.files.findIndex((f) => f.path === state.inspectPath);
      if (idx === -1) return;
      // In RTL, ArrowLeft moves to next photo, ArrowRight moves to previous photo
      const nextIdx = e.key === "ArrowLeft" ? idx + 1 : idx - 1;
      if (nextIdx >= 0 && nextIdx < state.files.length) {
        e.preventDefault();
        openInInspector(state.files[nextIdx].path);
      }
    } else if (e.key === "1") {
      document.querySelector('[data-tool="toggle"]')?.click();
    } else if (e.key === "2") {
      document.querySelector('[data-tool="brush_remove"]')?.click();
    } else if (e.key === "3") {
      document.querySelector('[data-tool="brush_keep"]')?.click();
    }
  });
}

// Boot
initEvents();
loadSystemInfo();
