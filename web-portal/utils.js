export function esc(value) {
  return String(value ?? "")
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;")
    .replace(/'/g, "&#39;");
}

export function initials(name) {
  const parts = String(name || "GA").trim().split(/\s+/).filter(Boolean);
  if (parts.length === 0) return "GA";
  if (parts.length === 1) return parts[0].slice(0, 2).toUpperCase();
  return (parts[0][0] + parts[parts.length - 1][0]).toUpperCase();
}

export function resolvePhotoUrl(...candidates) {
  for (const candidate of candidates) {
    const clean = String(candidate || "").trim();
    if (
      clean.startsWith("data:image/") ||
      clean.startsWith("https://") ||
      clean.startsWith("http://")
    ) {
      return clean;
    }
  }
  return "";
}

const DRIVE_ID_REGEX = /^[A-Za-z0-9_-]{10,120}$/;

export function extractGoogleDriveFileId(rawUrl) {
  const raw = String(rawUrl || "").trim();
  if (!raw) return null;
  let parsed;
  try {
    parsed = new URL(raw);
  } catch {
    return null;
  }
  const host = parsed.hostname.toLowerCase();
  const isDriveHost =
    host === "drive.google.com" ||
    host === "docs.google.com" ||
    host === "drive.usercontent.google.com" ||
    host === "lh3.googleusercontent.com";
  if (!isDriveHost) return null;

  const queryId = parsed.searchParams.get("id");
  if (queryId && DRIVE_ID_REGEX.test(queryId)) return queryId;

  const pathMatch = parsed.pathname.match(/\/(?:file\/)?d\/([A-Za-z0-9_-]{10,120})/);
  if (pathMatch && DRIVE_ID_REGEX.test(pathMatch[1])) return pathMatch[1];

  return null;
}

export function normalizeLogoUrl(rawInput) {
  const trimmed = String(rawInput || "").trim();
  if (!trimmed) return { ok: true, url: "", driveFileId: null };
  if (trimmed.length > 1000) {
    return { ok: false, error: "Logo URL is too long (maximum 1000 characters)." };
  }

  let parsed;
  try {
    parsed = new URL(trimmed);
  } catch {
    return { ok: false, error: "Enter a valid Google Drive share link or HTTPS image URL." };
  }

  if (parsed.protocol !== "https:") {
    return { ok: false, error: "Logo link must start with https://." };
  }

  const host = parsed.hostname.toLowerCase();
  if (
    !host ||
    host === "localhost" ||
    host === "127.0.0.1" ||
    host === "::1" ||
    host.endsWith(".local") ||
    host.startsWith("10.") ||
    host.startsWith("192.168.") ||
    /^172\.(1[6-9]|2\d|3[0-1])\./.test(host) ||
    host.startsWith("169.254.")
  ) {
    return { ok: false, error: "Private or local network URLs are not permitted." };
  }

  const driveId = extractGoogleDriveFileId(trimmed);
  if (driveId) {
    return {
      ok: true,
      url: `https://drive.google.com/thumbnail?id=${driveId}&sz=w1000`,
      driveFileId: driveId
    };
  }

  if (host === "drive.google.com" || host === "docs.google.com") {
    return {
      ok: false,
      error: "Could not find the Google Drive file ID. Share the image file and paste its link."
    };
  }

  return { ok: true, url: trimmed, driveFileId: null };
}

export function fallbackDriveImageUrl(rawUrl) {
  const driveId = extractGoogleDriveFileId(rawUrl);
  return driveId ? `https://lh3.googleusercontent.com/d/${driveId}` : "";
}

export function renderAvatar(name, photoUrl, previewUid = "") {
  const cleanUrl = resolvePhotoUrl(photoUrl);
  const label = esc(initials(name));
  const dataAttr = previewUid ? ` data-preview-photo-uid="${esc(previewUid)}" style="cursor:pointer;" title="Click to view photo"` : "";
  if (cleanUrl) {
    return `<div class="avatar-circle"${dataAttr}><img src="${esc(cleanUrl)}" alt="${esc(name)}" onerror="this.parentElement.textContent='${label}'" /></div>`;
  }
  return `<div class="avatar-circle"${dataAttr}>${label}</div>`;
}

export function formatCurrency(amount) {
  const num = Number(amount || 0);
  return `₹${num.toLocaleString("en-IN", { maximumFractionDigits: 0 })}`;
}

export function formatTimestamp(ts, fallback = "") {
  if (!ts) return fallback || "—";
  try {
    const date = typeof ts.toDate === "function" ? ts.toDate() : new Date(ts);
    if (Number.isNaN(date.getTime())) return fallback || "—";
    return date.toLocaleString("en-IN", {
      day: "2-digit",
      month: "short",
      year: "numeric",
      hour: "2-digit",
      minute: "2-digit"
    });
  } catch {
    return fallback || "—";
  }
}

export function statusBadge(status) {
  const s = String(status || "").toUpperCase();
  let cls = "badge-gray";
  if (["APPROVED", "ACTIVE", "PAID", "SUCCESS", "PRAYED_FOR", "VISITED"].includes(s)) cls = "badge-green";
  else if (["PENDING", "PENDING_VERIFICATION", "IN_REVIEW", "NEW"].includes(s)) cls = "badge-amber";
  else if (["REJECTED", "SUSPENDED", "FAILED", "OVERDUE"].includes(s)) cls = "badge-red";
  else if (["SUPER_ADMIN"].includes(s)) cls = "badge-gold";
  else if (["PASTOR", "BELIEVER", "WAIVED", "CLOSED"].includes(s)) cls = "badge-blue";
  return `<span class="badge ${cls}">${esc(s.replace(/_/g, " "))}</span>`;
}

export function randomId(prefix, len = 10) {
  const chars = "abcdefghijklmnopqrstuvwxyz0123456789";
  let out = "";
  const arr = new Uint8Array(len);
  crypto.getRandomValues(arr);
  for (const byte of arr) out += chars[byte % chars.length];
  return `${prefix}_${out}`;
}

export function downloadCsv(filename, headers, rows) {
  const escapeCell = (val) => {
    const str = String(val ?? "");
    return /[",\n]/.test(str) ? `"${str.replace(/"/g, '""')}"` : str;
  };
  const lines = [
    headers.map(escapeCell).join(","),
    ...rows.map((r) => r.map(escapeCell).join(","))
  ];
  const blob = new Blob(["\uFEFF" + lines.join("\n")], { type: "text/csv;charset=utf-8;" });
  const url = URL.createObjectURL(blob);
  const a = document.createElement("a");
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  document.body.removeChild(a);
  URL.revokeObjectURL(url);
}

export function showToast(message, type = "info") {
  const root = document.getElementById("toast-root");
  if (!root) return;
  const el = document.createElement("div");
  el.className = `toast ${type === "error" ? "toast-error" : type === "success" ? "toast-success" : ""}`;
  el.textContent = message;
  root.appendChild(el);
  setTimeout(() => {
    el.remove();
  }, 4200);
}

export function openModal(title, htmlContent, onBind) {
  const root = document.getElementById("modal-root");
  const titleEl = document.getElementById("modal-title");
  const bodyEl = document.getElementById("modal-body");
  titleEl.textContent = title;
  bodyEl.innerHTML = htmlContent;
  root.classList.remove("hidden");
  if (typeof onBind === "function") onBind(bodyEl);
}

export function closeModal() {
  document.getElementById("modal-root")?.classList.add("hidden");
}

const TECHNICAL_ERROR_MARKERS = [
  "firebase",
  "firestore",
  "googleapis",
  "projects/",
  "databases/",
  "documents/",
  "permission-denied",
  "permission_denied",
  "failed-precondition",
  "missing or insufficient",
  "auth/",
  "http://",
  "https://",
  "index",
  "quota",
  "token",
  "uid",
  "grpc"
];

export function friendlyErrorMessage(err, fallback = "Something went wrong. Please try again.") {
  if (!err) return fallback;
  const code = String(err.code || "").toLowerCase();

  if (code === "permission-denied" || code === "firestore/permission-denied") {
    return "You don't have permission to perform this action.";
  }
  if (code === "unauthenticated" || code === "auth/requires-recent-login") {
    return "Your session has expired. Please sign in again.";
  }
  if (code === "unavailable" || code === "deadline-exceeded" || code === "auth/network-request-failed") {
    return "Unable to connect right now. Please check your internet connection and try again.";
  }
  if (
    code === "auth/invalid-credential" ||
    code === "auth/wrong-password" ||
    code === "auth/user-not-found" ||
    code === "auth/invalid-email"
  ) {
    return "Invalid email or password. Please check your details and try again.";
  }
  if (code === "auth/too-many-requests" || code === "resource-exhausted") {
    return "Too many attempts right now. Please wait a few minutes and try again.";
  }
  if (code === "auth/popup-closed-by-user" || code === "auth/cancelled-popup-request") {
    return "Sign-in was cancelled.";
  }
  if (code === "auth/email-already-in-use") {
    return "An account with this email already exists. Please sign in instead.";
  }
  if (code === "auth/weak-password") {
    return "Please choose a stronger password (at least 6 characters).";
  }
  if (code === "auth/user-disabled") {
    return "This account is currently unavailable. Please contact your church administrator.";
  }

  const msg = String(err.message || "").trim();
  const lower = msg.toLowerCase();
  const looksTechnical = TECHNICAL_ERROR_MARKERS.some((m) => lower.includes(m));
  if (msg && msg.length <= 140 && !looksTechnical && !code.startsWith("auth/") && !code.startsWith("firestore/")) {
    return msg;
  }
  return fallback;
}

export const MAX_ATTACHMENT_DATA_URI_CHARS = 220000;
export const MAX_FIRESTORE_ATTACHMENT_CHARS = 250000;

export function isInlineUploadedImage(url) {
  return String(url || "").trim().toLowerCase().startsWith("data:image/");
}

export function isExternalAttachmentLink(url) {
  return String(url || "").trim().toLowerCase().startsWith("https://");
}

export function hasAttachmentImage(url) {
  return isInlineUploadedImage(url) || isExternalAttachmentLink(url);
}

export function estimateAttachmentBytes(url) {
  const clean = String(url || "").trim();
  return isInlineUploadedImage(clean) ? clean.length : 0;
}

export function formatStorageSize(bytes) {
  const n = Number(bytes || 0);
  if (n <= 0) return "0 KB";
  const kb = n / 1024;
  return kb < 1024 ? `${Math.max(1, Math.round(kb))} KB` : `${(kb / 1024).toFixed(2)} MB`;
}

export function normalizeAttachmentImageUrl(rawInput) {
  const trimmed = String(rawInput || "").trim();
  if (!trimmed) return { ok: true, url: "" };
  if (trimmed.toLowerCase().startsWith("data:image/")) {
    if (trimmed.length > MAX_FIRESTORE_ATTACHMENT_CHARS) {
      return { ok: false, error: "Image is too large for database storage. Pick a smaller image or use a Google Drive link." };
    }
    if (!trimmed.toLowerCase().includes(";base64,")) {
      return { ok: false, error: "Invalid image format." };
    }
    return { ok: true, url: trimmed };
  }
  return normalizeLogoUrl(trimmed);
}

export async function compressImageFileToDataUri(file, maxDimension = 1080, maxChars = MAX_ATTACHMENT_DATA_URI_CHARS) {
  if (!file) return "";
  const bitmapUrl = URL.createObjectURL(file);
  try {
    const img = await new Promise((resolve, reject) => {
      const el = new Image();
      el.onload = () => resolve(el);
      el.onerror = () => reject(new Error("Could not load selected image file."));
      el.src = bitmapUrl;
    });
    const dimSteps = [maxDimension, 900, 720, 560, 420];
    const qualitySteps = [0.8, 0.68, 0.56, 0.44, 0.34];
    let bestDataUri = "";
    for (const dim of dimSteps) {
      const largest = Math.max(img.width || 1, img.height || 1);
      const scale = largest > dim ? dim / largest : 1;
      const w = Math.max(1, Math.round((img.width || 1) * scale));
      const h = Math.max(1, Math.round((img.height || 1) * scale));
      const canvas = document.createElement("canvas");
      canvas.width = w;
      canvas.height = h;
      const ctx = canvas.getContext("2d");
      ctx.fillStyle = "#ffffff";
      ctx.fillRect(0, 0, w, h);
      ctx.drawImage(img, 0, 0, w, h);
      for (const q of qualitySteps) {
        bestDataUri = canvas.toDataURL("image/jpeg", q);
        if (bestDataUri.length <= maxChars) return bestDataUri;
      }
    }
    return bestDataUri;
  } finally {
    URL.revokeObjectURL(bitmapUrl);
  }
}

export function openImageLightbox(imageUrl, title = "Image Preview") {
  if (!hasAttachmentImage(imageUrl)) return;
  const fallback = fallbackDriveImageUrl(imageUrl);
  let zoom = 1;
  openModal(
    title || "Image Preview",
    `
      <div class="stack-sm">
        <div style="display:flex;justify-content:space-between;align-items:center;gap:8px;flex-wrap:wrap;">
          <span class="muted">Use buttons or click image to zoom</span>
          <div class="row-gap">
            <button class="btn btn-outline btn-sm" id="lb-zoom-out" type="button">− Zoom Out</button>
            <button class="btn btn-outline btn-sm" id="lb-zoom-reset" type="button">100%</button>
            <button class="btn btn-primary btn-sm" id="lb-zoom-in" type="button">+ Zoom In</button>
          </div>
        </div>
        <div style="overflow:auto;max-height:70vh;background:#0f172a;border-radius:12px;padding:12px;text-align:center;">
          <img id="lb-img" src="${esc(imageUrl)}" alt="${esc(title)}"
               ${fallback ? `onerror="if(!this.dataset.fb){this.dataset.fb='1';this.src='${esc(fallback)}';}"` : ""}
               style="max-width:100%;max-height:66vh;border-radius:8px;cursor:zoom-in;transition:transform .15s ease;transform-origin:center center;" />
        </div>
      </div>
    `,
    (body) => {
      const img = body.querySelector("#lb-img");
      const resetBtn = body.querySelector("#lb-zoom-reset");
      const applyZoom = (next) => {
        zoom = Math.max(1, Math.min(3.5, next));
        if (img) {
          img.style.transform = `scale(${zoom})`;
          img.style.cursor = zoom > 1 ? "zoom-out" : "zoom-in";
        }
        if (resetBtn) resetBtn.textContent = `${Math.round(zoom * 100)}%`;
      };
      body.querySelector("#lb-zoom-in")?.addEventListener("click", () => applyZoom(zoom + 0.5));
      body.querySelector("#lb-zoom-out")?.addEventListener("click", () => applyZoom(zoom - 0.5));
      resetBtn?.addEventListener("click", () => applyZoom(1));
      img?.addEventListener("click", () => applyZoom(zoom > 1.2 ? 1 : 2));
    }
  );
}


