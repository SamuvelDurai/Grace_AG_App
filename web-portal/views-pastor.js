import {
  compressImageFileToDataUri,
  downloadCsv,
  esc,
  estimateAttachmentBytes,
  fallbackDriveImageUrl,
  formatCurrency,
  formatStorageSize,
  formatTimestamp,
  hasAttachmentImage,
  isExternalAttachmentLink,
  isInlineUploadedImage,
  normalizeAttachmentImageUrl,
  normalizeLogoUrl,
  openImageLightbox,
  openModal,
  closeModal,
  renderAvatar,
  resolvePhotoUrl,
  statusBadge
} from "./utils.js";
import { resolveActiveDailyVerse, todayDateKey } from "./verses-catalog.js";

const FAMILY_ROLES = [
  "Head",
  "Father",
  "Mother",
  "Spouse",
  "Son",
  "Daughter",
  "Brother",
  "Sister",
  "Grandparent",
  "Relative"
];

const MONTH_NAMES = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"];
const MONTH_MAP = {
  jan: 1, january: 1,
  feb: 2, february: 2,
  mar: 3, march: 3,
  apr: 4, april: 4,
  may: 5,
  jun: 6, june: 6,
  jul: 7, july: 7,
  aug: 8, august: 8,
  sep: 9, sept: 9, september: 9,
  oct: 10, october: 10,
  nov: 11, november: 11,
  dec: 12, december: 12
};

export function parseFlexibleMonthDay(raw) {
  const input = String(raw || "").trim();
  if (!input) return null;

  let month = 0;
  let day = 0;

  // YYYY-MM-DD or YYYY/MM/DD
  let m = input.match(/^(\d{4})[-/](\d{1,2})[-/](\d{1,2})$/);
  if (m) {
    month = Number(m[2]);
    day = Number(m[3]);
  }

  // DD/MM/YYYY or DD-MM-YYYY
  if (!month) {
    m = input.match(/^(\d{1,2})[-/](\d{1,2})[-/](\d{4})$/);
    if (m) {
      day = Number(m[1]);
      month = Number(m[2]);
    }
  }

  // MM-DD
  if (!month) {
    m = input.match(/^(\d{2})-(\d{2})$/);
    if (m) {
      month = Number(m[1]);
      day = Number(m[2]);
    }
  }

  // "19 Nov" or "19 November 1995"
  if (!month) {
    m = input.match(/^(\d{1,2})\s+([A-Za-z]+)(?:[,\s]+\d{4})?$/);
    if (m && MONTH_MAP[m[2].toLowerCase()]) {
      day = Number(m[1]);
      month = MONTH_MAP[m[2].toLowerCase()];
    }
  }

  // "Nov 19" or "November 19, 1995"
  if (!month) {
    m = input.match(/^([A-Za-z]+)\s+(\d{1,2})(?:[,\s]+\d{4})?$/);
    if (m && MONTH_MAP[m[1].toLowerCase()]) {
      month = MONTH_MAP[m[1].toLowerCase()];
      day = Number(m[2]);
    }
  }

  if (month < 1 || month > 12 || day < 1 || day > 31) return null;
  const mm = String(month).padStart(2, "0");
  const dd = String(day).padStart(2, "0");
  return {
    monthDay: `${mm}-${dd}`,
    displayDate: `${day} ${MONTH_NAMES[month - 1]}`
  };
}

export function currentMonthKey(date = new Date()) {
  const y = date.getFullYear();
  const m = String(date.getMonth() + 1).padStart(2, "0");
  return `${y}_${m}`;
}

export function monthKeyToYm(monthKey) {
  const clean = String(monthKey || "").replace(/_/g, "");
  if (/^\d{6}$/.test(clean)) return clean;
  return currentMonthKey().replace(/_/g, "");
}

export function monthYearFromKey(monthKey) {
  const m = String(monthKey || "").trim().match(/^(\d{4})_(\d{2})$/);
  if (!m) return String(monthKey || "");
  const year = Number(m[1]);
  const monthIdx = Number(m[2]) - 1;
  if (monthIdx < 0 || monthIdx > 11) return String(monthKey || "");
  return new Date(year, monthIdx, 1).toLocaleDateString("en-US", { month: "long", year: "numeric" });
}

export function shortMonthFromKey(monthKey) {
  const m = String(monthKey || "").trim().match(/^(\d{4})_(\d{2})$/);
  if (!m) return String(monthKey || "");
  const year = Number(m[1]);
  const monthIdx = Number(m[2]) - 1;
  if (monthIdx < 0 || monthIdx > 11) return String(monthKey || "");
  return `${MONTH_NAMES[monthIdx]} ${year}`;
}

export function dueDateForMonthKey(monthKey) {
  return `10 ${shortMonthFromKey(monthKey)}`;
}

export function shiftMonthKey(monthKey, offsetMonths) {
  const m = String(monthKey || "").trim().match(/^(\d{4})_(\d{2})$/);
  const base = m ? new Date(Number(m[1]), Number(m[2]) - 1, 1) : new Date(new Date().getFullYear(), new Date().getMonth(), 1);
  base.setMonth(base.getMonth() + offsetMonths);
  return currentMonthKey(base);
}

export function resolveSubMonthKey(sub) {
  const rawKey = String(sub?.monthKey || "").trim();
  if (/^\d{4}_\d{2}$/.test(rawKey)) return rawKey;
  const label = String(sub?.monthYear || "").trim();
  if (label) {
    const m = label.match(/^([A-Za-z]+)\s+(\d{4})$/);
    if (m && MONTH_MAP[m[1].toLowerCase()]) {
      return `${m[2]}_${String(MONTH_MAP[m[1].toLowerCase()]).padStart(2, "0")}`;
    }
  }
  const idMatch = String(sub?.subscriptionId || "").match(/_(\d{4}_\d{2})$/);
  return idMatch ? idMatch[1] : "";
}

export function effectiveSubStatus(sub, now = new Date()) {
  const status = String(sub?.status || "PENDING").toUpperCase();
  if (status !== "PENDING") return status;
  const key = resolveSubMonthKey(sub);
  const curKey = currentMonthKey(now);
  if (key && key < curKey) return "OVERDUE";
  if (key && key === curKey && now.getDate() > 10) return "OVERDUE";
  return "PENDING";
}

function subPriority(status) {
  switch (status) {
    case "PAID": return 5;
    case "WAIVED": return 4;
    case "PENDING_VERIFICATION": return 3;
    case "OVERDUE": return 2;
    default: return 1;
  }
}

export function daysUntilMonthDay(monthDay) {
  const parts = String(monthDay || "").split("-");
  if (parts.length !== 2) return 999;
  const month = Number(parts[0]);
  const day = Number(parts[1]);
  if (!month || !day) return 999;

  const now = new Date();
  const today = new Date(now.getFullYear(), now.getMonth(), now.getDate());
  let next = new Date(now.getFullYear(), month - 1, day);
  if (next < today) {
    next = new Date(now.getFullYear() + 1, month - 1, day);
  }
  return Math.round((next.getTime() - today.getTime()) / (24 * 60 * 60 * 1000));
}

export function renderOverviewView(container, state, actions) {
  const approvedMembers = state.users.filter((u) => u.accountStatus === "APPROVED").length;
  const pendingUsers = state.users.filter((u) => u.accountStatus === "PENDING");
  const openPrayers = state.prayers.filter((p) => p.status === "NEW" || p.status === "IN_REVIEW");
  const curKey = currentMonthKey();
  const curLabel = shortMonthFromKey(curKey);
  const curCycleDeduped = new Map();
  for (const s of state.subscriptions) {
    if (resolveSubMonthKey(s) !== curKey) continue;
    const fKey = s.familyId || s.uid || s.subscriptionId;
    const prev = curCycleDeduped.get(fKey);
    if (!prev || subPriority(effectiveSubStatus(s)) > subPriority(effectiveSubStatus(prev))) {
      curCycleDeduped.set(fKey, s);
    }
  }
  const curCycleList = Array.from(curCycleDeduped.values());
  const paidThisCycleCount = curCycleList.filter((s) => s.status === "PAID" || s.status === "WAIVED").length;
  const overdueSubsCount = state.subscriptions.filter((s) => effectiveSubStatus(s) === "OVERDUE" && Number(s.amountDue || 0) > 0).length;

  const pendingSubs = state.subscriptions.filter((s) => s.status === "PENDING_VERIFICATION");
  const pendingOfferings = state.offerings.filter((o) => o.status === "PENDING");
  const totalVerifiedGiving = state.offerings
    .filter((o) => o.status === "SUCCESS")
    .reduce((sum, o) => sum + Number(o.amount || 0), 0);

  const activeVerseRes = resolveActiveDailyVerse(state.verses, state.dailyVerseConfig);
  const v = activeVerseRes.verse;
  const sourceLabel =
    activeVerseRes.source === "PASTOR_PINNED_TODAY"
      ? "Pastor Pinned Today"
      : activeVerseRes.source === "AUTO_DAILY"
      ? "Auto Daily Rotation"
      : "Pastor Featured";

  container.innerHTML = `
    <div class="grid-kpi">
      <div class="kpi-card">
        <div class="kpi-label">Approved Members</div>
        <div class="kpi-value">${approvedMembers}</div>
        <div class="kpi-sub">${state.users.length} total accounts</div>
      </div>
      <div class="kpi-card">
        <div class="kpi-label">Pending Approvals</div>
        <div class="kpi-value">${pendingUsers.length}</div>
        <div class="kpi-sub">${state.applications.filter((a) => a.status === "PENDING").length} applications</div>
      </div>
      <div class="kpi-card">
        <div class="kpi-label">Church Families</div>
        <div class="kpi-value">${state.families.length}</div>
        <div class="kpi-sub">${paidThisCycleCount} paid / waived in ${esc(curLabel)}${overdueSubsCount > 0 ? ` • ${overdueSubsCount} overdue` : ""}</div>
      </div>
      <div class="kpi-card">
        <div class="kpi-label">Open Prayer Requests</div>
        <div class="kpi-value">${openPrayers.length}</div>
        <div class="kpi-sub">${state.prayers.length} total submitted</div>
      </div>
      <div class="kpi-card">
        <div class="kpi-label">Pending Payment Checks</div>
        <div class="kpi-value">${pendingSubs.length + pendingOfferings.length}</div>
        <div class="kpi-sub">${formatCurrency(totalVerifiedGiving)} verified offerings</div>
      </div>
    </div>

    <div class="grid-2">
      <section class="card card-hero">
        <div class="row-between">
          <h3 class="card-title">Today's Active Daily Verse</h3>
          <span class="badge badge-gold">${esc(sourceLabel)}</span>
        </div>
        <p class="verse-quote">“${esc(v.textEnglish)}”</p>
        <p class="verse-tamil">${esc(v.textTamil)}</p>
        <div class="row-between">
          <span class="muted">— ${esc(v.bookReference)}</span>
          <button class="btn btn-gold btn-sm" id="ov-manage-verse" type="button">Manage Daily Verse</button>
        </div>
      </section>

      <section class="card">
        <div class="row-between" style="margin-bottom: 12px;">
          <div>
            <h3 class="card-title">Action Queue</h3>
            <p class="muted" style="margin:0;">Items needing Pastor or Admin attention right now</p>
          </div>
        </div>
        <div class="stack-sm">
          <div class="switch-row">
            <div>
              <strong>${pendingUsers.length} Pending Member Approval(s)</strong>
              <div class="muted">Approve new believers to unlock full app access</div>
            </div>
            <button class="btn btn-primary btn-sm" data-goto="members" type="button">Review</button>
          </div>
          <div class="switch-row">
            <div>
              <strong>${pendingSubs.length + pendingOfferings.length} Payment Verification(s)</strong>
              <div class="muted">Confirm UPI / cash monthly dues and offerings</div>
            </div>
            <button class="btn btn-primary btn-sm" data-goto="giving" type="button">Verify</button>
          </div>
          <div class="switch-row">
            <div>
              <strong>${openPrayers.length} Unanswered Prayer Request(s)</strong>
              <div class="muted">Mark prayed and share pastoral encouragement</div>
            </div>
            <button class="btn btn-primary btn-sm" data-goto="prayers" type="button">Respond</button>
          </div>
          ${(() => {
            const weekBirthdays = (state.celebrations || []).filter((c) => {
              const d = daysUntilMonthDay(c.monthDay);
              return d >= 0 && d <= 7;
            });
            const namesPreview = weekBirthdays
              .slice(0, 3)
              .map((c) => `${c.memberName} (${daysUntilMonthDay(c.monthDay) === 0 ? "TODAY" : c.displayDate})`)
              .join(", ");
            return `
              <div class="switch-row">
                <div>
                  <strong>🎂 ${weekBirthdays.length} Birthday(s) in the Next 7 Days</strong>
                  <div class="muted">${weekBirthdays.length > 0 ? esc(namesPreview) : "Weekly reminder for Pastor & Admin — add or sync member DOBs"}</div>
                </div>
                <button class="btn btn-gold btn-sm" data-goto="birthdays" type="button">Wish / View</button>
              </div>
            `;
          })()}
          <div class="switch-row">
            <div>
              <strong>🖼 Church Logo (Google Drive Link)</strong>
              <div class="muted">${state.churchConfig?.logoUrl ? "Custom church logo active — synced to Android app & Web Portal" : "Using default logo — paste a Google Drive share link to update"}</div>
            </div>
            <button class="btn btn-outline btn-sm" id="ov-change-logo" type="button">Change Logo</button>
          </div>
        </div>
      </section>
    </div>
  `;

  container.querySelector("#ov-manage-verse")?.addEventListener("click", () => actions.navigate("verses"));
  container.querySelectorAll("[data-goto]").forEach((btn) => {
    btn.addEventListener("click", () => actions.navigate(btn.dataset.goto));
  });
  container.querySelector("#ov-change-logo")?.addEventListener("click", () => {
    const currentLogo = state.churchConfig?.logoUrl || "";
    openModal(
      "Church Logo (Google Drive Link)",
      `
      <form id="modal-logo-form" class="stack-sm">
        <div style="display:flex;align-items:center;gap:14px;">
          <div id="modal-logo-preview" style="width:68px;height:68px;border-radius:16px;background:#eef4ff;border:1px solid #d7e3f4;display:flex;align-items:center;justify-content:center;overflow:hidden;font-size:28px;flex-shrink:0;">✝</div>
          <div class="muted" style="font-size:13px;">
            Paste a Google Drive share link (set to <strong>Anyone with the link → Viewer</strong>) or a direct HTTPS image URL. Syncs immediately to all Android phones &amp; Web Portal.
          </div>
        </div>
        <label class="field">
          <span>Google Drive Link or HTTPS Image URL</span>
          <input id="modal-logo-input" name="logoUrl" type="url" maxlength="1000" placeholder="https://drive.google.com/file/d/.../view?usp=sharing" value="${esc(currentLogo)}" />
        </label>
        <div id="modal-logo-feedback" class="muted" style="font-size:12px;"></div>
        <div class="row-gap" style="justify-content:flex-end;margin-top:8px;">
          <button class="btn btn-outline" type="button" id="modal-logo-reset">Reset Default</button>
          <button class="btn btn-primary" type="submit">Save Logo</button>
        </div>
      </form>
      `,
      (body) => {
        const input = body.querySelector("#modal-logo-input");
        const preview = body.querySelector("#modal-logo-preview");
        const feedback = body.querySelector("#modal-logo-feedback");

        const refreshPreview = () => {
          const val = input?.value || "";
          const parsed = normalizeLogoUrl(val);
          if (!parsed.ok) {
            feedback.textContent = parsed.error;
            feedback.style.color = "#c53030";
            preview.textContent = "✝";
            return;
          }
          if (!parsed.url) {
            feedback.textContent = "Default church logo will be used.";
            feedback.style.color = "#64748b";
            preview.textContent = "✝";
            return;
          }
          feedback.textContent = parsed.driveFileId
            ? "Google Drive link recognized & ready to save."
            : "Valid HTTPS image URL.";
          feedback.style.color = "#15803d";
          preview.textContent = "";
          const img = document.createElement("img");
          img.src = parsed.url;
          img.alt = "Church Logo Preview";
          img.style.width = "100%";
          img.style.height = "100%";
          img.style.objectFit = "cover";
          const fb = fallbackDriveImageUrl(parsed.url);
          let tried = false;
          img.onerror = () => {
            if (!tried && fb && img.src !== fb) {
              tried = true;
              img.src = fb;
            } else {
              preview.textContent = "✝";
            }
          };
          preview.appendChild(img);
        };

        refreshPreview();
        input?.addEventListener("input", refreshPreview);

        body.querySelector("#modal-logo-reset")?.addEventListener("click", async () => {
          const ok = await actions.updateChurchLogo("");
          if (ok) closeModal();
        });

        body.querySelector("#modal-logo-form")?.addEventListener("submit", async (e) => {
          e.preventDefault();
          const ok = await actions.updateChurchLogo(input?.value || "");
          if (ok) closeModal();
        });
      }
    );
  });
}

export function renderMembersView(container, state, actions) {
  const query = (state.ui.memberSearch || "").trim().toLowerCase();
  const statusFilter = state.ui.memberFilter || "ALL";
  const believerByUid = new Map();
  for (const b of state.believers || []) {
    if (!b.uid) continue;
    const prev = believerByUid.get(b.uid);
    if (!prev) {
      believerByUid.set(b.uid, b);
    } else {
      const mergedPhoto = resolvePhotoUrl(b.profilePhotoUrl, prev.profilePhotoUrl);
      const preferred = b.memberId === `mem_${b.uid}` ? b : prev;
      believerByUid.set(b.uid, { ...preferred, profilePhotoUrl: mergedPhoto });
    }
  }
  const appByUid = new Map((state.applications || []).map((a) => [a.uid, a]));

  const filtered = state.users.filter((u) => {
    if (statusFilter !== "ALL" && u.accountStatus !== statusFilter) return false;
    if (!query) return true;
    const b = believerByUid.get(u.uid);
    const haystack = [u.displayName, u.email, u.phoneNumber, u.membershipId, u.role, b?.familyRole]
      .join(" ")
      .toLowerCase();
    return haystack.includes(query);
  });

  const isSuperAdmin = state.currentUserProfile?.role === "SUPER_ADMIN";
  const isPastor = state.currentUserProfile?.role === "PASTOR";
  const currentUid = state.currentUserProfile?.uid || "";

  const rows = filtered
    .map((u) => {
      const believer = believerByUid.get(u.uid);
      const app = appByUid.get(u.uid);
      const photo = resolvePhotoUrl(believer?.profilePhotoUrl, u.photoUrl, app?.profilePhotoUrl);
      const isSelf = u.uid === currentUid;
      const isTargetSuperAdmin = u.role === "SUPER_ADMIN";
      const canManageStatusAndDelete =
        !isSelf &&
        !isTargetSuperAdmin &&
        (isSuperAdmin || (isPastor && u.role === "BELIEVER"));
      const canManageRole = isSuperAdmin && !isSelf && !isTargetSuperAdmin;
      const approveLabel = u.accountStatus === "SUSPENDED" ? "Reactivate" : "Approve";
      return `
        <tr>
          <td>
            <div class="member-cell">
              ${renderAvatar(u.displayName || u.email, photo, u.uid)}
              <div>
                <strong>${esc(u.displayName || "Unnamed Member")}</strong>
                <div class="muted">${esc(u.email || u.phoneNumber || u.uid)}</div>
              </div>
            </div>
          </td>
          <td><code>${esc(u.membershipId || believer?.membershipId || "—")}</code></td>
          <td>${esc(u.phoneNumber || believer?.phoneNumber || "—")}</td>
          <td>${statusBadge(u.role)}</td>
          <td>${statusBadge(u.accountStatus)}</td>
          <td>
            <div class="row-gap" style="flex-wrap:wrap;">
              <button class="btn btn-outline btn-sm" data-view-member="${esc(u.uid)}" type="button">Details</button>
              ${
                canManageStatusAndDelete && u.accountStatus !== "APPROVED"
                  ? `<button class="btn btn-success btn-sm" data-approve="${esc(u.uid)}" type="button">${approveLabel}</button>`
                  : ""
              }
              ${
                canManageStatusAndDelete && u.accountStatus === "APPROVED"
                  ? `<button class="btn btn-outline btn-sm" data-suspend="${esc(u.uid)}" type="button">Suspend</button>`
                  : ""
              }
              ${
                canManageStatusAndDelete && u.accountStatus === "PENDING"
                  ? `<button class="btn btn-danger btn-sm" data-reject="${esc(u.uid)}" type="button">Reject</button>`
                  : ""
              }
              ${
                canManageRole
                  ? `<button class="btn btn-outline btn-sm" data-role-modal="${esc(u.uid)}" type="button">Role / Status</button>`
                  : ""
              }
              ${
                canManageStatusAndDelete
                  ? `<button class="btn btn-danger btn-sm" data-delete-user="${esc(u.uid)}" type="button">Delete</button>`
                  : ""
              }
            </div>
          </td>
        </tr>
      `;
    })
    .join("");

  container.innerHTML = `
    <div class="toolbar">
      <input id="member-search" class="search-input" type="search" placeholder="Search by name, ID, phone, or email..." value="${esc(state.ui.memberSearch || "")}" />
      <div class="row-gap">
        <div class="tabs">
          ${["ALL", "PENDING", "APPROVED", "SUSPENDED"]
            .map(
              (f) =>
                `<button class="tab-btn ${statusFilter === f ? "active" : ""}" data-filter="${f}" type="button">${f}</button>`
            )
            .join("")}
        </div>
        <button id="btn-export-members" class="btn btn-outline btn-sm" type="button">Export CSV</button>
      </div>
    </div>

    <div class="table-wrap">
      <table>
        <thead>
          <tr>
            <th>Member</th>
            <th>Membership ID</th>
            <th>Phone</th>
            <th>Role</th>
            <th>Status</th>
            <th>Actions</th>
          </tr>
        </thead>
        <tbody>
          ${rows || `<tr><td colspan="6" class="empty-state">No members match your filter.</td></tr>`}
        </tbody>
      </table>
    </div>
  `;

  container.querySelector("#member-search")?.addEventListener("input", (e) => {
    const pos = e.target.selectionStart ?? e.target.value.length;
    state.ui.memberSearch = e.target.value;
    actions.rerender();
    const nextInput = document.getElementById("member-search");
    if (nextInput) {
      nextInput.focus();
      nextInput.setSelectionRange(pos, pos);
    }
  });

  container.querySelectorAll("[data-filter]").forEach((btn) => {
    btn.addEventListener("click", () => {
      state.ui.memberFilter = btn.dataset.filter;
      actions.rerender();
    });
  });

  container.querySelector("#btn-export-members")?.addEventListener("click", () => {
    downloadCsv(
      `grace-ag-members-${todayDateKey()}.csv`,
      ["Name", "Membership ID", "Phone", "Email", "Role", "Status", "Family ID"],
      filtered.map((u) => [
        u.displayName || "",
        u.membershipId || "",
        u.phoneNumber || "",
        u.email || "",
        u.role || "",
        u.accountStatus || "",
        u.familyId || ""
      ])
    );
  });

  container.querySelectorAll("[data-view-member]").forEach((btn) => {
    btn.addEventListener("click", () => {
      const uid = btn.dataset.viewMember;
      const u = state.users.find((x) => x.uid === uid);
      if (!u) return;
      const b = believerByUid.get(uid) || {};
      const app = appByUid.get(uid) || {};
      const pick = (k) => b[k] || app[k] || "";
      const photo = resolvePhotoUrl(b.profilePhotoUrl, u.photoUrl, app.profilePhotoUrl);
      const children = (Array.isArray(b.children) && b.children.length > 0 ? b.children : (Array.isArray(app.children) ? app.children : []));
      const groups = (Array.isArray(b.volunteeredGroups) && b.volunteeredGroups.length > 0 ? b.volunteeredGroups : (Array.isArray(app.volunteeredGroups) ? app.volunteeredGroups : []));
      const addrLine = [pick("address"), pick("pincode") ? `PIN: ${pick("pincode")}` : ""].filter(Boolean).join(", ");
      const doctrineOk = Boolean(b.acceptedChurchDoctrine || app.acceptedChurchDoctrine);
      const disciplineOk = Boolean(b.acceptedChurchDiscipline || app.acceptedChurchDiscipline);
      const titheOk = Boolean(b.committedToTitheOffering || app.committedToTitheOffering);
      const duesOk = Boolean(b.committedToMonthlyDues || app.committedToMonthlyDues);
      const hsBaptized = Boolean(b.holySpiritBaptized || app.holySpiritBaptized);

      openModal(
        `Member Profile — ${u.displayName || pick("fullName") || "Believer"}`,
        `
        <div class="stack-sm" style="max-height:70vh;overflow:auto;">
          <div class="member-cell" style="margin-bottom:4px;">
            ${renderAvatar(u.displayName || pick("fullName") || "Member", photo)}
            <div>
              <strong style="font-size:16px;">${esc(u.displayName || pick("fullName") || "Member")}</strong>
              <div class="muted">${esc(u.membershipId || b.membershipId || "Pending ID")} • ${esc(u.accountStatus || "PENDING")}</div>
            </div>
          </div>
          <div class="kv-row"><span class="muted">Mobile</span><strong>${esc(u.phoneNumber || pick("phoneNumber") || "—")}</strong></div>
          <div class="kv-row"><span class="muted">Email</span><strong>${esc(u.email || pick("email") || "—")}</strong></div>
          <div class="kv-row"><span class="muted">Gender / DOB</span><strong>${esc([pick("gender"), pick("dateOfBirth")].filter(Boolean).join(" • ") || "—")}</strong></div>
          <div class="kv-row"><span class="muted">Occupation</span><strong>${esc(pick("occupation") || "—")}</strong></div>
          <div class="kv-row"><span class="muted">Address</span><strong>${esc(addrLine || "—")}</strong></div>
          <hr style="border:none;border-top:1px solid var(--border);margin:4px 0;" />
          <div class="kv-row"><span class="muted">Marital Status</span><strong>${esc(String(pick("maritalStatus") || "SINGLE").replace(/_/g, " "))}</strong></div>
          ${pick("spouseName") ? `<div class="kv-row"><span class="muted">Spouse</span><strong>${esc(pick("spouseName"))}</strong></div>` : ""}
          ${pick("weddingAnniversary") ? `<div class="kv-row"><span class="muted">Anniversary</span><strong>${esc(pick("weddingAnniversary"))}</strong></div>` : ""}
          ${children.length > 0 ? `
            <div>
              <div class="muted" style="font-size:12px;font-weight:700;">Children (${children.length})</div>
              ${children.map((c, idx) => `<div style="font-size:13px;margin-top:2px;">• ${idx + 1}. <strong>${esc(c.name)}</strong> (${esc([c.gender, c.dateOfBirth ? `DOB: ${c.dateOfBirth}` : ""].filter(Boolean).join(" • "))})</div>`).join("")}
            </div>
          ` : ""}
          ${(pick("fatherName") || pick("motherName") || pick("parentsPhone")) ? `
            <hr style="border:none;border-top:1px solid var(--border);margin:4px 0;" />
            <div class="kv-row"><span class="muted">Father</span><strong>${esc(pick("fatherName") || "—")}</strong></div>
            <div class="kv-row"><span class="muted">Mother</span><strong>${esc(pick("motherName") || "—")}</strong></div>
            ${pick("parentsPhone") ? `<div class="kv-row"><span class="muted">Parents Phone</span><strong>${esc(pick("parentsPhone"))}</strong></div>` : ""}
          ` : ""}
          <hr style="border:none;border-top:1px solid var(--border);margin:4px 0;" />
          <div class="kv-row"><span class="muted">Water Baptism</span><strong>${esc(String(pick("baptismStatus") || "NOT_BAPTIZED").replace(/_/g, " "))}</strong></div>
          ${pick("baptismDate") ? `<div class="kv-row"><span class="muted">Baptism Date</span><strong>${esc(pick("baptismDate"))}</strong></div>` : ""}
          ${pick("baptismPlace") ? `<div class="kv-row"><span class="muted">Baptism Place</span><strong>${esc(pick("baptismPlace"))}</strong></div>` : ""}
          ${pick("baptizedBy") ? `<div class="kv-row"><span class="muted">Baptized By</span><strong>${esc(pick("baptizedBy"))}</strong></div>` : ""}
          <div class="kv-row"><span class="muted">Holy Spirit Baptism</span><strong>${hsBaptized ? "Yes" : "Not indicated"}</strong></div>
          <div class="kv-row"><span class="muted">Volunteered Groups</span><strong>${esc(groups.join(", ") || pick("ministryGroup") || "—")}</strong></div>
          <hr style="border:none;border-top:1px solid var(--border);margin:4px 0;" />
          <div style="font-size:12.5px;display:grid;gap:4px;">
            <div>${doctrineOk ? "✅" : "⬜"} Church Doctrine &amp; Statement of Faith</div>
            <div>${disciplineOk ? "✅" : "⬜"} Worship Fellowship &amp; Discipline</div>
            <div>${titheOk ? "✅" : "⬜"} Tithe &amp; Offering Commitment</div>
            <div>${duesOk ? "✅" : "⬜"} Monthly Family Subscription Support</div>
          </div>
        </div>
        `
      );
    });
  });

  container.querySelectorAll("[data-approve]").forEach((btn) => {
    btn.addEventListener("click", () => {
      const target = state.users.find((u) => u.uid === btn.dataset.approve);
      if (target) actions.updateUserRoleStatus(target.uid, target.role || "BELIEVER", "APPROVED");
    });
  });

  container.querySelectorAll("[data-suspend]").forEach((btn) => {
    btn.addEventListener("click", () => {
      const target = state.users.find((u) => u.uid === btn.dataset.suspend);
      if (target) actions.updateUserRoleStatus(target.uid, target.role || "BELIEVER", "SUSPENDED");
    });
  });

  container.querySelectorAll("[data-reject]").forEach((btn) => {
    btn.addEventListener("click", () => {
      const target = state.users.find((u) => u.uid === btn.dataset.reject);
      if (target) actions.updateUserRoleStatus(target.uid, target.role || "BELIEVER", "REJECTED");
    });
  });

  container.querySelectorAll("[data-delete-user]").forEach((btn) => {
    btn.addEventListener("click", () => {
      const target = state.users.find((u) => u.uid === btn.dataset.deleteUser);
      if (!target) return;
      openModal(
        "Permanently Delete User?",
        `
        <div class="stack-sm">
          <p style="margin:0;">
            Are you sure you want to permanently delete <strong>${esc(target.displayName || target.email || target.uid)}</strong> (${esc(target.role || "BELIEVER")})?
          </p>
          <p class="muted" style="margin:0;">
            This will remove their account, believer profile, directory listing, membership application, birthday entry, prayer requests, and family links. This action cannot be undone.
          </p>
          <div class="row-gap" style="justify-content:flex-end;margin-top:8px;">
            <button class="btn btn-outline" type="button" id="cancel-delete-user">Cancel</button>
            <button class="btn btn-danger" type="button" id="confirm-delete-user">Permanently Delete</button>
          </div>
        </div>
        `,
        (body) => {
          body.querySelector("#cancel-delete-user")?.addEventListener("click", closeModal);
          body.querySelector("#confirm-delete-user")?.addEventListener("click", async () => {
            const ok = await actions.permanentlyDeleteUser(target.uid);
            if (ok) closeModal();
          });
        }
      );
    });
  });

  container.querySelectorAll("[data-role-modal]").forEach((btn) => {
    btn.addEventListener("click", () => {
      const target = state.users.find((u) => u.uid === btn.dataset.roleModal);
      if (!target) return;
      openModal(
        `Manage ${target.displayName || target.email}`,
        `
        <form id="modal-role-form" class="stack-sm">
          <label class="field">
            <span>Role</span>
            <select name="role">
              <option value="BELIEVER" ${target.role === "BELIEVER" ? "selected" : ""}>BELIEVER</option>
              <option value="PASTOR" ${target.role === "PASTOR" ? "selected" : ""}>PASTOR</option>
              <option value="SUPER_ADMIN" ${target.role === "SUPER_ADMIN" ? "selected" : ""}>SUPER ADMIN</option>
            </select>
          </label>
          <label class="field">
            <span>Account Status</span>
            <select name="status">
              <option value="APPROVED" ${target.accountStatus === "APPROVED" ? "selected" : ""}>APPROVED</option>
              <option value="PENDING" ${target.accountStatus === "PENDING" ? "selected" : ""}>PENDING</option>
              <option value="SUSPENDED" ${target.accountStatus === "SUSPENDED" ? "selected" : ""}>SUSPENDED</option>
              <option value="REJECTED" ${target.accountStatus === "REJECTED" ? "selected" : ""}>REJECTED</option>
            </select>
          </label>
          <div class="row-gap" style="justify-content:flex-end;margin-top:8px;">
            <button class="btn btn-outline" type="button" id="cancel-role-modal">Cancel</button>
            <button class="btn btn-primary" type="submit">Save Changes</button>
          </div>
        </form>
        `,
        (body) => {
          body.querySelector("#cancel-role-modal")?.addEventListener("click", closeModal);
          body.querySelector("#modal-role-form")?.addEventListener("submit", async (e) => {
            e.preventDefault();
            const fd = new FormData(e.target);
            await actions.updateUserRoleStatus(target.uid, fd.get("role"), fd.get("status"));
            closeModal();
          });
        }
      );
    });
  });

  container.querySelectorAll("[data-preview-photo-uid]").forEach((el) => {
    el.addEventListener("click", () => {
      const uid = el.dataset.previewPhotoUid;
      const u = state.users.find((x) => x.uid === uid);
      const b = believerByUid.get(uid);
      const app = appByUid.get(uid);
      const name = u?.displayName || b?.fullName || "Church Member";
      const photo = resolvePhotoUrl(b?.profilePhotoUrl, u?.photoUrl, app?.profilePhotoUrl);
      openModal(
        name,
        `
        <div style="display:flex;flex-direction:column;align-items:center;gap:12px;padding:8px 0;">
          ${
            photo
              ? `<img src="${esc(photo)}" alt="${esc(name)}" style="width:220px;height:220px;border-radius:50%;object-fit:cover;border:3px solid #2b6cb0;" />`
              : `<div class="avatar-circle" style="width:140px;height:140px;font-size:44px;">${esc(name.slice(0, 2).toUpperCase())}</div><div class="muted">No profile photo uploaded yet.</div>`
          }
          <div class="muted">${esc(u?.membershipId || b?.membershipId || "Pending ID")} • ${esc(u?.phoneNumber || b?.phoneNumber || "")}</div>
        </div>
        `
      );
    });
  });
}

export function renderFamiliesView(container, state, actions) {
  const believerByUid = new Map(state.believers.map((b) => [b.uid, b]));
  const userByUid = new Map(state.users.map((u) => [u.uid, u]));

  // Count empty or duplicate solo family docs
  const uidToFams = new Map();
  for (const fam of state.families) {
    const uids = Array.from(
      new Set([...(Array.isArray(fam.linkedMemberUids) ? fam.linkedMemberUids : []), fam.headUid].filter(Boolean))
    );
    for (const uid of uids) {
      if (!uidToFams.has(uid)) uidToFams.set(uid, []);
      uidToFams.get(uid).push(fam);
    }
  }
  const removableDupIds = new Set();
  for (const fam of state.families) {
    const linked = Array.isArray(fam.linkedMemberUids) ? fam.linkedMemberUids : [];
    const deps = Array.isArray(fam.dependentMembers) ? fam.dependentMembers : [];
    if (!fam.headUid && linked.length === 0 && deps.length === 0) removableDupIds.add(fam.familyId);
  }
  for (const [uid, fams] of uidToFams.entries()) {
    if (fams.length < 2) continue;
    const joinedShared = fams.filter((f) => f.headUid && f.headUid !== uid);
    const multiMember = fams.filter(
      (f) => (Array.isArray(f.dependentMembers) && f.dependentMembers.length > 0) || (Array.isArray(f.linkedMemberUids) && f.linkedMemberUids.length > 1)
    );
    const best = joinedShared[0] || multiMember[0] || fams[0];
    for (const other of fams) {
      if (other.familyId === best.familyId) continue;
      const otherLinked = (Array.isArray(other.linkedMemberUids) ? other.linkedMemberUids : []).filter((x) => x && x !== uid);
      const otherDeps = (Array.isArray(other.dependentMembers) ? other.dependentMembers : []).filter((d) => d.linkedUid !== uid);
      if (otherLinked.length === 0 && otherDeps.length === 0) removableDupIds.add(other.familyId);
    }
  }

  const sortedFamilies = [...state.families].sort((a, b) => {
    const countA = 1 + (Array.isArray(a.dependentMembers) ? a.dependentMembers.filter((d) => !d.linkedUid || d.linkedUid !== a.headUid).length : 0);
    const countB = 1 + (Array.isArray(b.dependentMembers) ? b.dependentMembers.filter((d) => !d.linkedUid || d.linkedUid !== b.headUid).length : 0);
    return countB - countA;
  });

  const cards = sortedFamilies
    .map((fam) => {
      const headBeliever = fam.headUid ? believerByUid.get(fam.headUid) : null;
      const headUser = fam.headUid ? userByUid.get(fam.headUid) : null;
      const headPhoto = headBeliever?.profilePhotoUrl || headUser?.photoUrl || "";
      const deps = (Array.isArray(fam.dependentMembers) ? fam.dependentMembers : []).filter(
        (d) => !d.linkedUid || d.linkedUid !== fam.headUid
      );
      const linked = Array.isArray(fam.linkedMemberUids) ? fam.linkedMemberUids : [];
      const memberTags = deps
        .map((d) => {
          const linkedBeliever = d.linkedUid ? believerByUid.get(d.linkedUid) : null;
          const photo = linkedBeliever?.profilePhotoUrl || (d.linkedUid ? userByUid.get(d.linkedUid)?.photoUrl : "") || "";
          return `
            <div class="switch-row" style="padding:8px 12px;">
              <div class="member-cell">
                ${renderAvatar(d.name, photo)}
                <div>
                  <strong>${esc(d.name)}</strong>
                  <div class="muted">${esc(d.relationship || "Member")}${d.linkedUid ? " • Connected Account" : ""}</div>
                </div>
              </div>
              <div class="row-gap">
                <span class="badge badge-blue">${esc(d.relationship || "Member")}</span>
                <button class="btn btn-outline btn-sm" data-edit-role-family="${esc(fam.familyId)}" data-entry-id="${esc(d.id || "")}" data-linked-uid="${esc(d.linkedUid || "")}" data-entry-name="${esc(d.name || "Member")}" data-current-role="${esc(d.relationship || "Family Member")}" type="button">Role</button>
                <button class="btn btn-danger btn-sm" data-remove-member-family="${esc(fam.familyId)}" data-entry-id="${esc(d.id || "")}" data-linked-uid="${esc(d.linkedUid || "")}" data-entry-name="${esc(d.name || "Member")}" type="button">Remove</button>
              </div>
            </div>
          `;
        })
        .join("");

      return `
        <div class="card stack-sm">
          <div class="row-between">
            <div>
              <h3 class="card-title">${esc(fam.familyName || `${fam.headName || "Household"} Family`)}</h3>
              <div class="muted">${esc(fam.familyId)} • ${1 + deps.length} member(s) • ${linked.length} linked account(s)</div>
            </div>
            <div class="row-gap">
              ${statusBadge(fam.sharedSubscriptionStatus || "PENDING")}
              <button class="btn btn-primary btn-sm" data-connect-family="${esc(fam.familyId)}" type="button">+ Connect Believer</button>
              <button class="btn btn-danger btn-sm" data-delete-family="${esc(fam.familyId)}" data-family-name="${esc(fam.familyName || fam.headName || fam.familyId)}" type="button">Delete</button>
            </div>
          </div>
          <div class="switch-row" style="padding:10px 12px;background:var(--surface-soft, #f4f7fb);border-radius:10px;">
            <div class="member-cell">
              ${renderAvatar(fam.headName || "Head", headPhoto)}
              <div>
                <strong>${esc(fam.headName || "Unassigned Head")}</strong>
                <div class="muted">Household Head${fam.headPhone ? ` • ${esc(fam.headPhone)}` : ""}</div>
              </div>
            </div>
            <span class="badge badge-gold">HEAD</span>
          </div>
          <div class="stack-sm">
            ${memberTags || `<div class="muted">No other members in this household yet.</div>`}
          </div>
        </div>
      `;
    })
    .join("");

  container.innerHTML = `
    <div class="toolbar">
      <p class="muted" style="margin:0;">Manage church households, assign family roles or transfer Household Head, and clean duplicate solo families.</p>
      <div class="row-gap">
        ${
          removableDupIds.size > 0
            ? `<button class="btn btn-primary btn-sm" id="cleanup-duplicate-families-btn" type="button">Clean Duplicate Families (${removableDupIds.size})</button>`
            : ""
        }
        <span class="chip">${state.families.length} Households</span>
      </div>
    </div>
    <div class="stack-md">
      ${cards || `<div class="card empty-state">No families created yet.</div>`}
    </div>
  `;

  container.querySelector("#cleanup-duplicate-families-btn")?.addEventListener("click", async () => {
    await actions.cleanupDuplicateFamilies();
  });

  container.querySelectorAll("[data-connect-family]").forEach((btn) => {
    btn.addEventListener("click", () => {
      const fam = state.families.find((f) => f.familyId === btn.dataset.connectFamily);
      if (!fam) return;
      const existingUids = new Set([...(Array.isArray(fam.linkedMemberUids) ? fam.linkedMemberUids : []), fam.headUid].filter(Boolean));
      const candidates = state.users.filter((u) => !existingUids.has(u.uid));
      const options = candidates
        .map((u) => `<option value="${esc(u.uid)}">${esc(u.displayName || u.email)} (${esc(u.membershipId || u.phoneNumber || "No ID")})</option>`)
        .join("");
      openModal(
        `Connect Believer to ${fam.familyName || fam.headName}`,
        candidates.length === 0
          ? `<p class="muted">All registered believers are already connected to this household.</p>`
          : `
        <form id="connect-member-form" class="stack-sm">
          <label class="field">
            <span>Select Registered Believer</span>
            <select name="memberUid" required>${options}</select>
          </label>
          <label class="field">
            <span>Family Role / Relationship</span>
            <select name="role" required>
              ${FAMILY_ROLES.map((r) => `<option value="${r}">${r}</option>`).join("")}
            </select>
          </label>
          <div class="row-gap" style="justify-content:flex-end;margin-top:8px;">
            <button class="btn btn-outline" type="button" id="cancel-connect">Cancel</button>
            <button class="btn btn-primary" type="submit">Connect to Family</button>
          </div>
        </form>
        `,
        (body) => {
          body.querySelector("#cancel-connect")?.addEventListener("click", closeModal);
          body.querySelector("#connect-member-form")?.addEventListener("submit", async (e) => {
            e.preventDefault();
            const fd = new FormData(e.target);
            await actions.connectBelieverToFamily(fam.familyId, fd.get("memberUid"), fd.get("role"));
            closeModal();
          });
        }
      );
    });
  });

  container.querySelectorAll("[data-edit-role-family]").forEach((btn) => {
    btn.addEventListener("click", () => {
      const famId = btn.dataset.editRoleFamily;
      const entryId = btn.dataset.entryId;
      const linkedUid = btn.dataset.linkedUid;
      const entryName = btn.dataset.entryName;
      const currentRole = btn.dataset.currentRole;
      const roleOptions = (linkedUid ? ["Head", ...FAMILY_ROLES.filter((r) => r !== "Head")] : FAMILY_ROLES.filter((r) => r !== "Head"))
        .map((r) => `<option value="${r}" ${r.toLowerCase() === String(currentRole).toLowerCase() ? "selected" : ""}>${r === "Head" ? "Head (Transfer Head)" : r}</option>`)
        .join("");
      openModal(
        `Update Role for ${entryName}`,
        `
        <form id="edit-role-form" class="stack-sm">
          <label class="field">
            <span>Household Role</span>
            <select name="role" required>${roleOptions}</select>
          </label>
          <div class="row-gap" style="justify-content:flex-end;margin-top:8px;">
            <button class="btn btn-outline" type="button" id="cancel-edit-role">Cancel</button>
            <button class="btn btn-primary" type="submit">Save Role</button>
          </div>
        </form>
        `,
        (body) => {
          body.querySelector("#cancel-edit-role")?.addEventListener("click", closeModal);
          body.querySelector("#edit-role-form")?.addEventListener("submit", async (e) => {
            e.preventDefault();
            const fd = new FormData(e.target);
            await actions.updateFamilyMemberRole(famId, entryId, linkedUid, fd.get("role"));
            closeModal();
          });
        }
      );
    });
  });

  container.querySelectorAll("[data-remove-member-family]").forEach((btn) => {
    btn.addEventListener("click", async () => {
      const { removeMemberFamily, entryId, linkedUid, entryName } = btn.dataset;
      if (!confirm(`Remove ${entryName} from this family and switch them to Individual?`)) return;
      await actions.removeMemberFromFamily(removeMemberFamily, entryId, linkedUid);
    });
  });

  container.querySelectorAll("[data-delete-family]").forEach((btn) => {
    btn.addEventListener("click", async () => {
      const { deleteFamily, familyName } = btn.dataset;
      if (!confirm(`Delete household "${familyName}"? Individual believer accounts will remain intact.`)) return;
      await actions.deleteFamily(deleteFamily);
    });
  });
}

export function renderDailyVerseView(container, state, actions) {
  const autoEnabled = state.dailyVerseConfig?.autoDailyEnabled !== false;
  const active = resolveActiveDailyVerse(state.verses, state.dailyVerseConfig);
  const v = active.verse;

  const verseItems = state.verses
    .map((item) => {
      const isPinned = item.pinDateKey === todayDateKey();
      return `
        <div class="card stack-sm">
          <div class="row-between">
            <div class="row-gap">
              <strong>${esc(item.bookReference)}</strong>
              ${isPinned ? `<span class="badge badge-gold">Pinned Today</span>` : ""}
            </div>
            <button class="btn btn-danger btn-sm" data-delete-verse="${esc(item.verseId)}" type="button">Delete</button>
          </div>
          <p style="margin:0;">${esc(item.textEnglish)}</p>
          ${item.textTamil && item.textTamil !== item.textEnglish ? `<p class="muted" style="margin:0;">${esc(item.textTamil)}</p>` : ""}
          ${item.devotionalEnglish ? `<div class="muted">Devotional: ${esc(item.devotionalEnglish)}</div>` : ""}
          <div class="muted">Published by ${esc(item.publishedByPastor || "Pastor")} • ${formatTimestamp(item.createdAt, item.scheduledDate)}</div>
        </div>
      `;
    })
    .join("");

  container.innerHTML = `
    <div class="grid-2" style="margin-bottom:20px;">
      <section class="card card-hero">
        <div class="row-between">
          <h3 class="card-title">Live on All Believer Phones Today</h3>
          <span class="badge badge-gold">${esc(active.source.replace(/_/g, " "))}</span>
        </div>
        <p class="verse-quote">“${esc(v.textEnglish)}”</p>
        <p class="verse-tamil">${esc(v.textTamil)}</p>
        <div class="muted">— ${esc(v.bookReference)} (Pool: ${active.poolSize} verses)</div>
      </section>

      <section class="card stack-sm">
        <h3 class="card-title">Auto Daily Bible Verse Automation</h3>
        <p class="muted" style="margin:0;">
          When enabled, GRACE AG automatically serves a different English + Tamil Bible verse to every member each day at 6:00 AM. Any verse you pin for today overrides the rotation for that day.
        </p>
        <div class="switch-row">
          <div>
            <strong>Auto Verse Daily</strong>
            <div class="muted">${autoEnabled ? "Active — rotates automatically every day" : "Paused — shows your latest published verse"}</div>
          </div>
          <label class="switch">
            <input id="toggle-auto-verse" type="checkbox" ${autoEnabled ? "checked" : ""} />
            <span class="switch-slider"></span>
          </label>
        </div>
        <div class="muted">Last updated by: ${esc(state.dailyVerseConfig?.updatedByName || "Default")}</div>
      </section>
    </div>

    <div class="grid-2">
      <section class="card">
        <h3 class="card-title" style="margin-bottom:14px;">Create &amp; Publish Daily Bible Verse</h3>
        <form id="verse-form" class="stack-sm">
          <label class="field">
            <span>Bible Reference *</span>
            <input name="bookReference" required placeholder="Enter book, chapter, and verse" maxlength="140" />
          </label>
          <label class="field">
            <span>Verse Text (English) *</span>
            <textarea name="textEnglish" required placeholder="Enter the scripture verse in English..."></textarea>
          </label>
          <label class="field">
            <span>Verse Text (Tamil — optional)</span>
            <textarea name="textTamil" placeholder="தமிழ் வேத வசனம் (விருப்பத்திற்குரியது)..."></textarea>
          </label>
          <label class="field">
            <span>Short Pastoral Reflection (English — optional)</span>
            <textarea name="devotionalEnglish" placeholder="Encouragement note for the church..."></textarea>
          </label>
          <label class="checkbox-row">
            <input type="checkbox" name="pinForToday" checked />
            <span>Pin as Today's Verse immediately (overrides Auto-Verse for today)</span>
          </label>
          <button class="btn btn-primary btn-lg" type="submit">Publish Daily Verse</button>
        </form>
      </section>

      <section class="stack-sm">
        <h3 class="card-title">Pastor Published Verses (${state.verses.length})</h3>
        ${verseItems || `<div class="card empty-state">No custom pastor verses published yet. Built-in 31-day catalog is active.</div>`}
      </section>
    </div>
  `;

  container.querySelector("#toggle-auto-verse")?.addEventListener("change", (e) => {
    actions.setAutoDailyVerse(e.target.checked);
  });

  container.querySelector("#verse-form")?.addEventListener("submit", async (e) => {
    e.preventDefault();
    const fd = new FormData(e.target);
    const ok = await actions.publishVerse({
      bookReference: fd.get("bookReference"),
      textEnglish: fd.get("textEnglish"),
      textTamil: fd.get("textTamil"),
      devotionalEnglish: fd.get("devotionalEnglish"),
      pinForToday: fd.get("pinForToday") === "on"
    });
    if (ok) e.target.reset();
  });

  container.querySelectorAll("[data-delete-verse]").forEach((btn) => {
    btn.addEventListener("click", () => {
      if (confirm("Delete this published Bible verse?")) {
        actions.deleteVerse(btn.dataset.deleteVerse);
      }
    });
  });
}

function renderAttachmentThumbHtml(imageUrl, title, removeAttrName, itemId) {
  if (!hasAttachmentImage(imageUrl)) return "";
  const isInline = isInlineUploadedImage(imageUrl);
  const sizeLabel = isInline ? formatStorageSize(estimateAttachmentBytes(imageUrl)) : "Drive / Link • 0 KB";
  const fallback = fallbackDriveImageUrl(imageUrl);
  return `
    <div style="position:relative;border-radius:12px;overflow:hidden;border:1px solid var(--border);background:#f1f5f9;">
      <img src="${esc(imageUrl)}" alt="${esc(title)}"
           data-zoom-img="${esc(imageUrl)}" data-zoom-title="${esc(title)}"
           ${fallback ? `onerror="if(!this.dataset.fb){this.dataset.fb='1';this.src='${esc(fallback)}';}"` : ""}
           style="width:100%;max-height:220px;object-fit:cover;display:block;cursor:zoom-in;" />
      <div style="display:flex;justify-content:space-between;align-items:center;padding:6px 10px;background:#f8fafc;border-top:1px solid var(--border);gap:8px;flex-wrap:wrap;">
        <span class="muted" style="font-size:12px;">Tap image to zoom • ${esc(sizeLabel)}</span>
        <button class="btn btn-outline btn-sm" ${removeAttrName}="${esc(itemId)}" type="button" style="color:var(--danger);border-color:var(--danger);">Remove Image Only</button>
      </div>
    </div>
  `;
}

function renderStorageSummaryBar(items, sectionLabel, cleanupBtnPrefix) {
  const inlineItems = items.filter((it) => isInlineUploadedImage(it.imageUrl));
  const driveCount = items.filter((it) => isExternalAttachmentLink(it.imageUrl)).length;
  if (inlineItems.length === 0 && driveCount === 0) return "";
  const totalBytes = inlineItems.reduce((sum, it) => sum + estimateAttachmentBytes(it.imageUrl), 0);
  const cutoff = Date.now() - 30 * 24 * 60 * 60 * 1000;
  const oldCount = inlineItems.filter((it) => {
    const ms = Number(it.createdAtMillis || 0) || (it.createdAt?.toDate ? it.createdAt.toDate().getTime() : 0);
    return ms <= 0 || ms < cutoff;
  }).length;
  return `
    <div class="card" style="padding:12px 14px;background:${oldCount > 0 ? "#fffbeb" : "#f8fafc"};border-color:${oldCount > 0 ? "#fcd34d" : "var(--border)"};">
      <div class="row-between" style="flex-wrap:wrap;gap:10px;">
        <div>
          <strong>${esc(sectionLabel)} Media Storage: ${inlineItems.length} uploaded (${esc(formatStorageSize(totalBytes))}) • ${driveCount} Drive links (0 KB)</strong>
          <div class="muted" style="font-size:12px;">${oldCount > 0 ? `${oldCount} uploaded image(s) are older than 30 days.` : "Remove images anytime without deleting posts or RSVPs."}</div>
        </div>
        ${
          inlineItems.length > 0
            ? `<div class="row-gap">
                 ${oldCount > 0 ? `<button class="btn btn-outline btn-sm" id="${cleanupBtnPrefix}-old" type="button">Clean 30d+ (${oldCount})</button>` : ""}
                 <button class="btn btn-danger btn-sm" id="${cleanupBtnPrefix}-all" type="button">Clear All Uploaded (${inlineItems.length})</button>
               </div>`
            : ""
        }
      </div>
    </div>
  `;
}

function bindHybridAttachmentInputs(formEl, stateHolder) {
  const fileInput = formEl.querySelector("[data-attach-file]");
  const linkInput = formEl.querySelector("[data-attach-link]");
  const statusEl = formEl.querySelector("[data-attach-status]");
  const previewWrap = formEl.querySelector("[data-attach-preview-wrap]");
  const previewImg = formEl.querySelector("[data-attach-preview-img]");
  const clearBtn = formEl.querySelector("[data-attach-clear]");

  const updatePreview = (url, label) => {
    stateHolder.imageUrl = url;
    if (statusEl) statusEl.textContent = label || "";
    if (previewWrap && previewImg) {
      if (hasAttachmentImage(url)) {
        previewImg.src = url;
        previewWrap.style.display = "block";
      } else {
        previewImg.removeAttribute("src");
        previewWrap.style.display = "none";
      }
    }
  };

  fileInput?.addEventListener("change", async () => {
    const file = fileInput.files?.[0];
    if (!file) return;
    if (statusEl) statusEl.textContent = "Compressing image...";
    try {
      const dataUri = await compressImageFileToDataUri(file);
      if (linkInput) linkInput.value = "";
      updatePreview(dataUri, `Compressed gallery photo ready (${formatStorageSize(dataUri.length)})`);
    } catch (err) {
      updatePreview("", err?.message || "Could not compress selected image.");
    }
  });

  linkInput?.addEventListener("input", () => {
    const raw = linkInput.value.trim();
    if (!raw) {
      if (!isInlineUploadedImage(stateHolder.imageUrl)) updatePreview("", "");
      return;
    }
    const res = normalizeAttachmentImageUrl(raw);
    if (res.ok) {
      if (fileInput) fileInput.value = "";
      updatePreview(res.url, "Google Drive / HTTPS image ready (0 KB DB storage)");
    } else {
      stateHolder.imageUrl = "";
      if (statusEl) statusEl.textContent = res.error;
      if (previewWrap) previewWrap.style.display = "none";
    }
  });

  clearBtn?.addEventListener("click", () => {
    if (fileInput) fileInput.value = "";
    if (linkInput) linkInput.value = "";
    updatePreview("", "");
  });

  return { reset: () => updatePreview("", "") };
}

export function renderAnnouncementsView(container, state, actions) {
  const list = state.announcements
    .map(
      (a) => `
      <div class="card stack-sm">
        <div class="row-between">
          <div class="row-gap">
            <strong>${esc(a.titleEnglish)}</strong>
            <span class="badge badge-blue">${esc((a.category || "GENERAL_NOTICE").replace(/_/g, " "))}</span>
          </div>
          <button class="btn btn-danger btn-sm" data-delete-ann="${esc(a.announcementId)}" type="button">Delete</button>
        </div>
        ${renderAttachmentThumbHtml(a.imageUrl, a.titleEnglish, "data-remove-ann-img", a.announcementId)}
        ${a.titleTamil && a.titleTamil !== a.titleEnglish ? `<div class="muted"><strong>${esc(a.titleTamil)}</strong></div>` : ""}
        <p style="margin:0;">${esc(a.bodyEnglish)}</p>
        ${a.bodyTamil && a.bodyTamil !== a.bodyEnglish ? `<p class="muted" style="margin:0;">${esc(a.bodyTamil)}</p>` : ""}
        <div class="muted">By ${esc(a.authorName || "Pastor")} • ${formatTimestamp(a.createdAt, a.publishDate)}</div>
      </div>
    `
    )
    .join("");

  container.innerHTML = `
    <div class="grid-2">
      <section class="card">
        <h3 class="card-title" style="margin-bottom:14px;">Publish Church Announcement</h3>
        <form id="ann-form" class="stack-sm">
          <label class="field">
            <span>Category</span>
            <select name="category">
              <option value="SUNDAY_SERVICE">Sunday Service</option>
              <option value="FASTING_PRAYER">Fasting Prayer</option>
              <option value="YOUTH_MEETING">Youth Meeting</option>
              <option value="WOMENS_FELLOWSHIP">Women's Fellowship</option>
              <option value="MENS_FELLOWSHIP">Men's Fellowship</option>
              <option value="CHILDRENS_MINISTRY">Children's Ministry</option>
              <option value="SPECIAL_EVENT">Special Event</option>
              <option value="GENERAL_NOTICE">General Notice</option>
              <option value="EMERGENCY_NOTICE">Urgent / Emergency</option>
            </select>
          </label>
          <label class="field">
            <span>Title (English) *</span>
            <input name="titleEnglish" required placeholder="Enter announcement title" />
          </label>
          <label class="field">
            <span>Title (Tamil — optional)</span>
            <input name="titleTamil" placeholder="வெள்ளி உபவாச ஜெபக் கூட்டம்" />
          </label>
          <label class="field">
            <span>Message (English) *</span>
            <textarea name="bodyEnglish" required placeholder="Details, timings, and venue..."></textarea>
          </label>
          <label class="field">
            <span>Message (Tamil — optional)</span>
            <textarea name="bodyTamil" placeholder="தமிழ் அறிவிப்பு விவரங்கள்..."></textarea>
          </label>
          <div class="card" style="padding:12px;background:#f8fafc;">
            <strong style="font-size:13px;">Image Attachment (Optional — Gallery or Google Drive Link)</strong>
            <div class="stack-sm" style="margin-top:8px;">
              <label class="field">
                <span>Upload Image (Auto-Compressed)</span>
                <input type="file" accept="image/*" data-attach-file />
              </label>
              <label class="field">
                <span>Or Paste Google Drive / HTTPS Image Link (0 KB DB storage)</span>
                <input type="url" data-attach-link placeholder="https://drive.google.com/file/d/.../view" />
              </label>
              <div class="muted" data-attach-status style="font-size:12px;"></div>
              <div data-attach-preview-wrap style="display:none;">
                <img data-attach-preview-img alt="Attachment preview" style="width:100%;max-height:150px;object-fit:cover;border-radius:8px;margin-bottom:6px;" />
                <button class="btn btn-outline btn-sm" data-attach-clear type="button">Remove Image</button>
              </div>
            </div>
          </div>
          <button class="btn btn-primary btn-lg" type="submit">Broadcast Announcement</button>
        </form>
      </section>

      <section class="stack-sm">
        <h3 class="card-title">Published Announcements (${state.announcements.length})</h3>
        ${renderStorageSummaryBar(state.announcements, "Announcements", "cleanup-ann")}
        ${list || `<div class="card empty-state">No announcements published yet.</div>`}
      </section>
    </div>
  `;

  const annAttachState = { imageUrl: "" };
  const annForm = container.querySelector("#ann-form");
  const annPicker = annForm ? bindHybridAttachmentInputs(annForm, annAttachState) : null;

  annForm?.addEventListener("submit", async (e) => {
    e.preventDefault();
    const fd = new FormData(e.target);
    const ok = await actions.publishAnnouncement({
      category: fd.get("category"),
      titleEnglish: fd.get("titleEnglish"),
      titleTamil: fd.get("titleTamil"),
      bodyEnglish: fd.get("bodyEnglish"),
      bodyTamil: fd.get("bodyTamil"),
      imageUrl: annAttachState.imageUrl
    });
    if (ok) {
      e.target.reset();
      annPicker?.reset();
    }
  });

  container.querySelectorAll("[data-delete-ann]").forEach((btn) => {
    btn.addEventListener("click", () => {
      if (confirm("Delete this announcement and any attached image?")) actions.deleteAnnouncement(btn.dataset.deleteAnn);
    });
  });

  container.querySelectorAll("[data-remove-ann-img]").forEach((btn) => {
    btn.addEventListener("click", () => {
      if (confirm("Remove only the image to free storage? The announcement text will stay published.")) {
        actions.removeAnnouncementImage(btn.dataset.removeAnnImg);
      }
    });
  });

  container.querySelector("#cleanup-ann-old")?.addEventListener("click", () => {
    if (confirm("Clear uploaded announcement images older than 30 days? Text & Drive links remain intact.")) {
      actions.cleanupAnnouncementImages(30);
    }
  });

  container.querySelector("#cleanup-ann-all")?.addEventListener("click", () => {
    if (confirm("Clear ALL uploaded announcement images? Text & Drive links remain intact.")) {
      actions.cleanupAnnouncementImages(0);
    }
  });

  container.querySelectorAll("[data-zoom-img]").forEach((imgEl) => {
    imgEl.addEventListener("click", () => openImageLightbox(imgEl.dataset.zoomImg, imgEl.dataset.zoomTitle));
  });
}

export function renderPrayersView(container, state, actions) {
  const cards = state.prayers
    .map(
      (p) => `
      <div class="card stack-sm">
        <div class="row-between">
          <div>
            <strong>${esc(p.title)}</strong>
            <div class="muted">From: ${esc(p.isAnonymous ? "Anonymous Believer" : p.requesterName || "Member")} • Privacy: ${esc((p.privacy || "PASTOR_ONLY").replace(/_/g, " "))} • ${formatTimestamp(p.createdAt, p.dateSubmitted)}</div>
          </div>
          ${statusBadge(p.status)}
        </div>
        <p style="margin:0;">${esc(p.description)}</p>
        <form class="row-gap prayer-reply-form" data-prayer-id="${esc(p.requestId)}">
          <select name="status" style="padding:8px 10px;border-radius:8px;border:1px solid #d5d0c6;">
            ${["NEW", "IN_REVIEW", "PRAYED_FOR", "CLOSED"]
              .map((s) => `<option value="${s}" ${p.status === s ? "selected" : ""}>${s.replace(/_/g, " ")}</option>`)
              .join("")}
          </select>
          <input name="pastoralNote" style="flex:1;min-width:220px;padding:8px 10px;border-radius:8px;border:1px solid #d5d0c6;" placeholder="Write a pastoral prayer note..." value="${esc(p.pastoralNote || "")}" />
          <button class="btn btn-primary btn-sm" type="submit">Save Response</button>
        </form>
      </div>
    `
    )
    .join("");

  container.innerHTML = `
    <div class="stack-md">
      ${cards || `<div class="card empty-state">No prayer requests received yet.</div>`}
    </div>
  `;

  container.querySelectorAll(".prayer-reply-form").forEach((form) => {
    form.addEventListener("submit", (e) => {
      e.preventDefault();
      const fd = new FormData(form);
      actions.updatePrayerRequest(form.dataset.prayerId, fd.get("status"), fd.get("pastoralNote"));
    });
  });
}

export function renderGivingView(container, state, actions) {
  const tab = state.ui.givingTab || "subscriptions";
  const curMonth = currentMonthKey();
  const selectedMonth = state.ui.givingMonth || curMonth;
  const subStatusFilter = state.ui.givingStatusFilter || "ALL";
  const offStatusFilter = state.ui.givingOffFilter || "ALL";

  const recentKeys = [];
  for (let offset = 1; offset >= -11; offset--) {
    recentKeys.push(shiftMonthKey(curMonth, offset));
  }
  const extraKeys = state.subscriptions
    .map((s) => resolveSubMonthKey(s))
    .filter((k) => /^\d{4}_\d{2}$/.test(k));
  const selectableMonths = Array.from(new Set([...recentKeys, ...extraKeys])).sort((a, b) => b.localeCompare(a));

  const targetMonthForGen = selectedMonth === "ALL" ? curMonth : selectedMonth;
  const periodSubs =
    selectedMonth === "ALL"
      ? [...state.subscriptions]
      : state.subscriptions.filter((s) => resolveSubMonthKey(s) === selectedMonth);

  const sortedPeriodSubs = periodSubs.sort((a, b) => {
    const keyCmp = resolveSubMonthKey(b).localeCompare(resolveSubMonthKey(a));
    if (keyCmp !== 0) return keyCmp;
    return String(a.familyName || a.memberName || "").localeCompare(String(b.familyName || b.memberName || ""));
  });

  const filteredSubs = sortedPeriodSubs.filter((s) => {
    const eff = effectiveSubStatus(s);
    if (subStatusFilter === "VERIFY") return eff === "PENDING_VERIFICATION";
    if (subStatusFilter === "UNPAID") return eff === "PENDING" || eff === "OVERDUE";
    if (subStatusFilter === "PAID") return eff === "PAID" || eff === "WAIVED";
    return true;
  });

  const filteredOfferings = state.offerings.filter((o) => {
    if (offStatusFilter === "ALL") return true;
    return String(o.status || "").toUpperCase() === offStatusFilter;
  });

  // Accurate period summary metrics
  const duesCollected = sortedPeriodSubs
    .filter((s) => s.status === "PAID")
    .reduce((sum, s) => sum + Number(s.amountPaid || s.amountDue || 0), 0);
  const paidBillsCount = sortedPeriodSubs.filter((s) => s.status === "PAID").length;
  const verifySubsCount = state.subscriptions.filter((s) => s.status === "PENDING_VERIFICATION").length;
  const pendingOffCount = state.offerings.filter((o) => o.status === "PENDING").length;
  const unpaidPeriodSubs = sortedPeriodSubs.filter((s) => {
    const eff = effectiveSubStatus(s);
    return (eff === "PENDING" || eff === "OVERDUE") && Number(s.amountDue || 0) > 0;
  });
  const overduePeriodCount = unpaidPeriodSubs.filter((s) => effectiveSubStatus(s) === "OVERDUE").length;
  const outstandingPeriodAmount = unpaidPeriodSubs.reduce((sum, s) => sum + Number(s.amountDue || 0), 0);
  const verifiedOfferingsTotal = state.offerings
    .filter((o) => o.status === "SUCCESS")
    .reduce((sum, o) => sum + Number(o.amount || 0), 0);

  const subRows = filteredSubs
    .map((s) => {
      const eff = effectiveSubStatus(s);
      const famKey = s.familyId || s.uid || "";
      return `
      <tr>
        <td>
          <strong>${esc(s.familyName || s.memberName || "Family")}</strong>
          <div class="muted">${esc(s.membershipId || "")}${Number(s.familyMemberCount || 1) > 1 ? ` • ${Number(s.familyMemberCount)} members` : ""}</div>
          ${s.rejectionReason ? `<div class="muted" style="color:var(--rose-700);">Note: ${esc(s.rejectionReason)}</div>` : ""}
        </td>
        <td>
          <strong>${esc(s.monthYear || monthYearFromKey(resolveSubMonthKey(s)) || "—")}</strong>
          <div class="muted">${s.dueDate ? `Due ${esc(s.dueDate)}` : ""}</div>
        </td>
        <td>
          <strong>${formatCurrency(s.amountDue)}</strong>
          ${s.status === "PAID" && Number(s.amountPaid || 0) > 0 ? `<div class="muted">Paid ${formatCurrency(s.amountPaid)}</div>` : ""}
        </td>
        <td>
          ${esc(s.paymentMethod || "—")}
          ${s.paidByName ? `<div class="muted">By ${esc(s.paidByName)}</div>` : ""}
          <div class="muted">${esc(s.transactionReference || s.receiptNumber || "")}</div>
        </td>
        <td>${statusBadge(eff)}</td>
        <td>
          <div class="row-gap" style="flex-wrap:wrap;">
            ${
              famKey
                ? `<button class="btn btn-outline btn-sm" data-sub-history="${esc(famKey)}" data-fam-title="${esc(s.familyName || s.memberName || "Family")}" type="button">History</button>`
                : ""
            }
            ${
              s.status !== "PAID" && s.status !== "WAIVED"
                ? `<button class="btn btn-success btn-sm" data-verify-sub="${esc(s.subscriptionId)}" type="button">${s.status === "PENDING_VERIFICATION" ? "Verify Paid" : "Mark Paid"}</button>`
                : ""
            }
            ${
              s.status === "PENDING_VERIFICATION"
                ? `<button class="btn btn-danger btn-sm" data-reject-sub="${esc(s.subscriptionId)}" type="button">Reject</button>`
                : ""
            }
            ${
              eff === "PENDING" || eff === "OVERDUE"
                ? `<button class="btn btn-outline btn-sm" data-waive-sub="${esc(s.subscriptionId)}" type="button">Waive</button>`
                : ""
            }
          </div>
        </td>
      </tr>
    `;
    })
    .join("");

  const offRows = filteredOfferings
    .map(
      (o) => `
      <tr>
        <td>
          <strong>${esc(o.donorName || "Believer")}</strong>
          <div class="muted">${esc(o.membershipId || "")}</div>
        </td>
        <td>${esc((o.category || "OFFERING").replace(/_/g, " "))}</td>
        <td><strong>${formatCurrency(o.amount)}</strong></td>
        <td>${esc(o.paymentMethod || "—")}<div class="muted">${esc(o.transactionReference || o.receiptNumber || "")}</div></td>
        <td>${statusBadge(o.status)}</td>
        <td>
          <div class="row-gap">
            ${
              o.status !== "SUCCESS"
                ? `<button class="btn btn-success btn-sm" data-verify-off="${esc(o.transactionId)}" data-status="SUCCESS" type="button">Verify</button>`
                : ""
            }
            ${
              o.status === "PENDING"
                ? `<button class="btn btn-danger btn-sm" data-verify-off="${esc(o.transactionId)}" data-status="FAILED" type="button">Mark Failed</button>`
                : ""
            }
          </div>
        </td>
      </tr>
    `
    )
    .join("");

  container.innerHTML = `
    <div class="grid-kpi">
      <div class="kpi-card">
        <div class="kpi-label">${selectedMonth === "ALL" ? "All-Time Dues Collected" : `${esc(shortMonthFromKey(selectedMonth))} Dues Collected`}</div>
        <div class="kpi-value">${formatCurrency(duesCollected)}</div>
        <div class="kpi-sub">${paidBillsCount} / ${sortedPeriodSubs.length} household bills paid</div>
      </div>
      <div class="kpi-card">
        <div class="kpi-label">Unpaid &amp; Overdue</div>
        <div class="kpi-value">${unpaidPeriodSubs.length}</div>
        <div class="kpi-sub">${overduePeriodCount} overdue • ${formatCurrency(outstandingPeriodAmount)} due</div>
      </div>
      <div class="kpi-card">
        <div class="kpi-label">Awaiting Verification</div>
        <div class="kpi-value">${verifySubsCount + pendingOffCount}</div>
        <div class="kpi-sub">${verifySubsCount} dues • ${pendingOffCount} offerings</div>
      </div>
      <div class="kpi-card">
        <div class="kpi-label">Verified Offerings Total</div>
        <div class="kpi-value">${formatCurrency(verifiedOfferingsTotal)}</div>
        <div class="kpi-sub">${state.offerings.filter((o) => o.status === "SUCCESS").length} verified gifts</div>
      </div>
    </div>

    <div class="toolbar">
      <div class="tabs">
        <button class="tab-btn ${tab === "subscriptions" ? "active" : ""}" data-gtab="subscriptions" type="button">Monthly Family Dues (${sortedPeriodSubs.length})</button>
        <button class="tab-btn ${tab === "offerings" ? "active" : ""}" data-gtab="offerings" type="button">Voluntary Offerings (${state.offerings.length})</button>
      </div>
      <div class="row-gap" style="flex-wrap:wrap;">
        ${
          tab === "subscriptions"
            ? `<button id="btn-generate-dues" class="btn btn-primary btn-sm" type="button">+ Generate ${esc(shortMonthFromKey(targetMonthForGen))} Dues</button>`
            : ""
        }
        <button id="btn-export-giving" class="btn btn-outline btn-sm" type="button">Export Ledger CSV</button>
      </div>
    </div>

    ${
      tab === "subscriptions"
        ? `
      <div class="toolbar" style="margin-bottom:14px;">
        <div class="row-gap" style="flex-wrap:wrap;">
          ${selectedMonth !== "ALL" ? `<button id="btn-prev-month" class="btn btn-outline btn-sm" type="button" title="Previous Month">◀</button>` : ""}
          <select id="giving-month-select" style="padding:7px 12px;border-radius:8px;border:1px solid #d5d0c6;background:var(--white);font-weight:700;">
            <option value="ALL" ${selectedMonth === "ALL" ? "selected" : ""}>All Months (Full History)</option>
            ${selectableMonths
              .map(
                (k) =>
                  `<option value="${esc(k)}" ${selectedMonth === k ? "selected" : ""}>${esc(monthYearFromKey(k))}${k === curMonth ? " (Current)" : ""}</option>`
              )
              .join("")}
          </select>
          ${selectedMonth !== "ALL" ? `<button id="btn-next-month" class="btn btn-outline btn-sm" type="button" title="Next Month">▶</button>` : ""}
        </div>
        <div class="tabs">
          <button class="tab-btn ${subStatusFilter === "ALL" ? "active" : ""}" data-sub-filter="ALL" type="button">All (${sortedPeriodSubs.length})</button>
          <button class="tab-btn ${subStatusFilter === "VERIFY" ? "active" : ""}" data-sub-filter="VERIFY" type="button">Verify (${sortedPeriodSubs.filter((s) => effectiveSubStatus(s) === "PENDING_VERIFICATION").length})</button>
          <button class="tab-btn ${subStatusFilter === "UNPAID" ? "active" : ""}" data-sub-filter="UNPAID" type="button">Unpaid / Overdue (${unpaidPeriodSubs.length})</button>
          <button class="tab-btn ${subStatusFilter === "PAID" ? "active" : ""}" data-sub-filter="PAID" type="button">Paid / Waived (${sortedPeriodSubs.filter((s) => s.status === "PAID" || s.status === "WAIVED").length})</button>
        </div>
      </div>`
        : `
      <div class="toolbar" style="margin-bottom:14px;">
        <span class="muted">Review UPI / cash voluntary offerings and issue official receipts</span>
        <div class="tabs">
          <button class="tab-btn ${offStatusFilter === "ALL" ? "active" : ""}" data-off-filter="ALL" type="button">All (${state.offerings.length})</button>
          <button class="tab-btn ${offStatusFilter === "PENDING" ? "active" : ""}" data-off-filter="PENDING" type="button">Pending (${state.offerings.filter((o) => o.status === "PENDING").length})</button>
          <button class="tab-btn ${offStatusFilter === "SUCCESS" ? "active" : ""}" data-off-filter="SUCCESS" type="button">Verified (${state.offerings.filter((o) => o.status === "SUCCESS").length})</button>
          <button class="tab-btn ${offStatusFilter === "FAILED" ? "active" : ""}" data-off-filter="FAILED" type="button">Rejected (${state.offerings.filter((o) => o.status === "FAILED").length})</button>
        </div>
      </div>`
    }

    <div class="table-wrap">
      ${
        tab === "subscriptions"
          ? `
        <table>
          <thead><tr><th>Family / Member</th><th>Month &amp; Due Date</th><th>Amount</th><th>Method / Ref</th><th>Status</th><th>Actions</th></tr></thead>
          <tbody>${subRows || `<tr><td colspan="6" class="empty-state">No monthly dues match this month or filter. Click Generate ${esc(shortMonthFromKey(targetMonthForGen))} Dues to bill active church households.</td></tr>`}</tbody>
        </table>`
          : `
        <table>
          <thead><tr><th>Donor</th><th>Category</th><th>Amount</th><th>Method / Ref</th><th>Status</th><th>Actions</th></tr></thead>
          <tbody>${offRows || `<tr><td colspan="6" class="empty-state">No offerings match this filter.</td></tr>`}</tbody>
        </table>`
      }
    </div>
  `;

  container.querySelectorAll("[data-gtab]").forEach((btn) => {
    btn.addEventListener("click", () => {
      state.ui.givingTab = btn.dataset.gtab;
      actions.rerender();
    });
  });

  container.querySelector("#giving-month-select")?.addEventListener("change", (e) => {
    state.ui.givingMonth = e.target.value;
    actions.rerender();
  });

  container.querySelector("#btn-prev-month")?.addEventListener("click", () => {
    if (selectedMonth !== "ALL") {
      state.ui.givingMonth = shiftMonthKey(selectedMonth, -1);
      actions.rerender();
    }
  });

  container.querySelector("#btn-next-month")?.addEventListener("click", () => {
    if (selectedMonth !== "ALL") {
      state.ui.givingMonth = shiftMonthKey(selectedMonth, 1);
      actions.rerender();
    }
  });

  container.querySelectorAll("[data-sub-filter]").forEach((btn) => {
    btn.addEventListener("click", () => {
      state.ui.givingStatusFilter = btn.dataset.subFilter;
      actions.rerender();
    });
  });

  container.querySelectorAll("[data-off-filter]").forEach((btn) => {
    btn.addEventListener("click", () => {
      state.ui.givingOffFilter = btn.dataset.offFilter;
      actions.rerender();
    });
  });

  container.querySelector("#btn-generate-dues")?.addEventListener("click", () => {
    actions.generateFamilyDues(targetMonthForGen);
  });

  container.querySelector("#btn-export-giving")?.addEventListener("click", () => {
    if (tab === "subscriptions") {
      downloadCsv(
        `grace-ag-monthly-dues-${selectedMonth === "ALL" ? todayDateKey() : selectedMonth}.csv`,
        ["Family", "Member ID", "Month Key", "Month", "Amount Due", "Amount Paid", "Method", "Transaction Ref", "Status", "Receipt"],
        filteredSubs.map((s) => [
          s.familyName || s.memberName,
          s.membershipId,
          resolveSubMonthKey(s),
          s.monthYear || monthYearFromKey(resolveSubMonthKey(s)),
          s.amountDue,
          s.amountPaid,
          s.paymentMethod,
          s.transactionReference,
          effectiveSubStatus(s),
          s.receiptNumber
        ])
      );
    } else {
      downloadCsv(
        `grace-ag-offerings-${todayDateKey()}.csv`,
        ["Donor", "Member ID", "Category", "Amount", "Method", "Transaction Ref", "Status", "Receipt"],
        filteredOfferings.map((o) => [
          o.donorName,
          o.membershipId,
          o.category,
          o.amount,
          o.paymentMethod,
          o.transactionReference,
          o.status,
          o.receiptNumber
        ])
      );
    }
  });

  container.querySelectorAll("[data-verify-sub]").forEach((btn) => {
    btn.addEventListener("click", () => actions.verifySubscription(btn.dataset.verifySub, true));
  });

  container.querySelectorAll("[data-reject-sub]").forEach((btn) => {
    btn.addEventListener("click", () => {
      const sub = state.subscriptions.find((s) => s.subscriptionId === btn.dataset.rejectSub);
      if (!sub) return;
      openModal(
        `Reject Payment Claim (${sub.monthYear || "Monthly Due"})`,
        `
        <form id="modal-reject-sub-form" class="stack-sm">
          <p class="muted" style="margin:0;">
            Household: <strong>${esc(sub.familyName || sub.memberName || "Family")}</strong> • Ref: <code>${esc(sub.transactionReference || "—")}</code>
          </p>
          <label class="field">
            <span>Reason shown to household members</span>
            <input name="reason" maxlength="240" value="Payment reference could not be verified. Please check UTR / cash receipt and resubmit." required />
          </label>
          <div class="row-gap" style="justify-content:flex-end;margin-top:8px;">
            <button class="btn btn-outline" type="button" id="cancel-reject-sub">Cancel</button>
            <button class="btn btn-danger" type="submit">Reject Claim</button>
          </div>
        </form>
        `,
        (body) => {
          body.querySelector("#cancel-reject-sub")?.addEventListener("click", closeModal);
          body.querySelector("#modal-reject-sub-form")?.addEventListener("submit", async (e) => {
            e.preventDefault();
            const fd = new FormData(e.target);
            await actions.verifySubscription(sub.subscriptionId, false, fd.get("reason"));
            closeModal();
          });
        }
      );
    });
  });

  container.querySelectorAll("[data-waive-sub]").forEach((btn) => {
    btn.addEventListener("click", () => {
      const sub = state.subscriptions.find((s) => s.subscriptionId === btn.dataset.waiveSub);
      if (!sub) return;
      if (confirm(`Waive ${formatCurrency(sub.amountDue)} due for ${sub.familyName || sub.memberName} (${sub.monthYear || "this month"})?`)) {
        actions.waiveSubscription(sub.subscriptionId);
      }
    });
  });

  container.querySelectorAll("[data-sub-history]").forEach((btn) => {
    btn.addEventListener("click", () => {
      const famKey = btn.dataset.subHistory;
      const famTitle = btn.dataset.famTitle || "Family";
      const history = state.subscriptions
        .filter((s) => (s.familyId || s.uid) === famKey)
        .sort((a, b) => resolveSubMonthKey(b).localeCompare(resolveSubMonthKey(a)));
      const totalPaid = history
        .filter((s) => s.status === "PAID")
        .reduce((sum, s) => sum + Number(s.amountPaid || s.amountDue || 0), 0);
      const unpaidList = history.filter((s) => {
        const eff = effectiveSubStatus(s);
        return (eff === "PENDING" || eff === "OVERDUE") && Number(s.amountDue || 0) > 0;
      });
      const totalDue = unpaidList.reduce((sum, s) => sum + Number(s.amountDue || 0), 0);
      const overdueCount = unpaidList.filter((s) => effectiveSubStatus(s) === "OVERDUE").length;

      const histRows = history
        .map((h) => {
          const eff = effectiveSubStatus(h);
          return `
          <tr>
            <td>
              <strong>${esc(h.monthYear || monthYearFromKey(resolveSubMonthKey(h)) || "—")}</strong>
              ${h.paidDate ? `<div class="muted">Paid ${esc(h.paidDate)}</div>` : h.dueDate ? `<div class="muted">Due ${esc(h.dueDate)}</div>` : ""}
            </td>
            <td>
              <strong>${formatCurrency(h.status === "PAID" && h.amountPaid ? h.amountPaid : h.amountDue)}</strong>
              ${h.paidByName ? `<div class="muted">By ${esc(h.paidByName)}</div>` : ""}
            </td>
            <td>
              ${statusBadge(eff)}
              ${h.receiptNumber ? `<div class="muted">${esc(h.receiptNumber)}</div>` : ""}
              ${h.rejectionReason ? `<div class="muted" style="color:var(--rose-700);">${esc(h.rejectionReason)}</div>` : ""}
            </td>
          </tr>
        `;
        })
        .join("");

      openModal(
        `Monthly Due History — ${famTitle}`,
        `
        <div class="stack-sm">
          <div class="switch-row">
            <div>
              <strong>Total Paid: ${formatCurrency(totalPaid)}</strong>
              <div class="muted">${history.filter((s) => s.status === "PAID").length} paid • ${history.length} total cycle(s)</div>
            </div>
            <div style="text-align:right;">
              <strong style="color:${totalDue > 0 ? "var(--rose-700)" : "var(--emerald-700)"};">
                ${totalDue > 0 ? `Due: ${formatCurrency(totalDue)}` : "All Clear"}
              </strong>
              ${overdueCount > 0 ? `<div class="muted" style="color:var(--rose-700);">${overdueCount} overdue</div>` : ""}
            </div>
          </div>
          <div class="table-wrap">
            <table>
              <thead><tr><th>Month</th><th>Amount</th><th>Status / Receipt</th></tr></thead>
              <tbody>${histRows || `<tr><td colspan="3" class="empty-state">No monthly history yet.</td></tr>`}</tbody>
            </table>
          </div>
        </div>
        `
      );
    });
  });

  container.querySelectorAll("[data-verify-off]").forEach((btn) => {
    btn.addEventListener("click", () => actions.verifyOffering(btn.dataset.verifyOff, btn.dataset.status));
  });
}

export function renderEventsView(container, state, actions) {
  const list = state.events
    .map(
      (ev) => `
      <div class="card stack-sm">
        <div class="row-between">
          <div>
            <strong>${esc(ev.titleEnglish)}</strong>
            <div class="muted">${esc(ev.eventDate)} • ${esc(ev.startTime || "")}${ev.venue ? ` • ${esc(ev.venue)}` : ""}</div>
          </div>
          <div class="row-gap">
            <span class="badge badge-green">${Number(ev.registeredCount || 0)} / ${Number(ev.capacity || 200)} RSVPs</span>
            <button class="btn btn-danger btn-sm" data-delete-event="${esc(ev.eventId)}" type="button">Delete</button>
          </div>
        </div>
        ${renderAttachmentThumbHtml(ev.imageUrl, ev.titleEnglish, "data-remove-ev-img", ev.eventId)}
        ${ev.descriptionEnglish ? `<p style="margin:0;">${esc(ev.descriptionEnglish)}</p>` : ""}
      </div>
    `
    )
    .join("");

  container.innerHTML = `
    <div class="grid-2">
      <section class="card">
        <h3 class="card-title" style="margin-bottom:14px;">Create Church Event</h3>
        <form id="event-form" class="stack-sm">
          <label class="field">
            <span>Event Title (English) *</span>
            <input name="titleEnglish" required placeholder="Enter event title" />
          </label>
          <label class="field">
            <span>Event Title (Tamil — optional)</span>
            <input name="titleTamil" placeholder="புத்தாண்டு ஆராதனை" />
          </label>
          <label class="field">
            <span>Category</span>
            <select name="category">
              <option value="SUNDAY_SERVICE">Sunday Service</option>
              <option value="FASTING_PRAYER">Fasting Prayer</option>
              <option value="YOUTH_EVENT">Youth Event</option>
              <option value="OUTREACH_MISSION">Outreach &amp; Mission</option>
              <option value="SPECIAL_FESTIVAL">Special Festival</option>
              <option value="OTHER_EVENT">Other Event</option>
            </select>
          </label>
          <div class="grid-2">
            <label class="field">
              <span>Event Date *</span>
              <input name="eventDate" required placeholder="Enter event date" />
            </label>
            <label class="field">
              <span>Time</span>
              <input name="startTime" placeholder="09:00 AM" />
            </label>
          </div>
          <div class="grid-2">
            <label class="field">
              <span>Venue</span>
              <input name="venue" placeholder="Main Sanctuary" />
            </label>
            <label class="field">
              <span>Capacity</span>
              <input name="capacity" type="number" min="1" max="10000" value="300" />
            </label>
          </div>
          <label class="field">
            <span>Description</span>
            <textarea name="descriptionEnglish" placeholder="Event schedule and notes..."></textarea>
          </label>
          <div class="card" style="padding:12px;background:#f8fafc;">
            <strong style="font-size:13px;">Event Poster / Flyer (Optional — Gallery or Google Drive Link)</strong>
            <div class="stack-sm" style="margin-top:8px;">
              <label class="field">
                <span>Upload Poster (Auto-Compressed)</span>
                <input type="file" accept="image/*" data-attach-file />
              </label>
              <label class="field">
                <span>Or Paste Google Drive / HTTPS Image Link (0 KB DB storage)</span>
                <input type="url" data-attach-link placeholder="https://drive.google.com/file/d/.../view" />
              </label>
              <div class="muted" data-attach-status style="font-size:12px;"></div>
              <div data-attach-preview-wrap style="display:none;">
                <img data-attach-preview-img alt="Event poster preview" style="width:100%;max-height:150px;object-fit:cover;border-radius:8px;margin-bottom:6px;" />
                <button class="btn btn-outline btn-sm" data-attach-clear type="button">Remove Image</button>
              </div>
            </div>
          </div>
          <button class="btn btn-primary btn-lg" type="submit">Publish Event</button>
        </form>
      </section>

      <section class="stack-sm">
        <h3 class="card-title">Upcoming &amp; Scheduled Events (${state.events.length})</h3>
        ${renderStorageSummaryBar(state.events, "Events", "cleanup-ev")}
        ${list || `<div class="card empty-state">No church events created yet.</div>`}
      </section>
    </div>
  `;

  const evAttachState = { imageUrl: "" };
  const evForm = container.querySelector("#event-form");
  const evPicker = evForm ? bindHybridAttachmentInputs(evForm, evAttachState) : null;

  evForm?.addEventListener("submit", async (e) => {
    e.preventDefault();
    const fd = new FormData(e.target);
    const ok = await actions.createEvent({
      titleEnglish: fd.get("titleEnglish"),
      titleTamil: fd.get("titleTamil"),
      category: fd.get("category"),
      eventDate: fd.get("eventDate"),
      startTime: fd.get("startTime"),
      venue: fd.get("venue"),
      capacity: Number(fd.get("capacity") || 300),
      descriptionEnglish: fd.get("descriptionEnglish"),
      imageUrl: evAttachState.imageUrl
    });
    if (ok) {
      e.target.reset();
      evPicker?.reset();
    }
  });

  container.querySelectorAll("[data-delete-event]").forEach((btn) => {
    btn.addEventListener("click", () => {
      if (confirm("Delete this event and any attached image?")) actions.deleteEvent(btn.dataset.deleteEvent);
    });
  });

  container.querySelectorAll("[data-remove-ev-img]").forEach((btn) => {
    btn.addEventListener("click", () => {
      if (confirm("Remove only the event flyer to free storage? Event details and RSVPs will stay intact.")) {
        actions.removeEventImage(btn.dataset.removeEvImg);
      }
    });
  });

  container.querySelector("#cleanup-ev-old")?.addEventListener("click", () => {
    if (confirm("Clear uploaded event images older than 30 days? Event details, RSVPs & Drive links remain intact.")) {
      actions.cleanupEventImages(30);
    }
  });

  container.querySelector("#cleanup-ev-all")?.addEventListener("click", () => {
    if (confirm("Clear ALL uploaded event images? Event details, RSVPs & Drive links remain intact.")) {
      actions.cleanupEventImages(0);
    }
  });

  container.querySelectorAll("[data-zoom-img]").forEach((imgEl) => {
    imgEl.addEventListener("click", () => openImageLightbox(imgEl.dataset.zoomImg, imgEl.dataset.zoomTitle));
  });
}

export function renderBirthdaysView(container, state, actions) {
  const celebrations = state.celebrations || [];
  const todayList = celebrations.filter((c) => daysUntilMonthDay(c.monthDay) === 0);
  const weekList = celebrations.filter((c) => {
    const d = daysUntilMonthDay(c.monthDay);
    return d >= 0 && d <= 7;
  });

  const believerByUid = new Map(state.believers.map((b) => [b.uid, b]));
  const userByUid = new Map(state.users.map((u) => [u.uid, u]));

  const whatsappUrlFor = (cel, tamil = false) => {
    const b = cel.memberUid ? believerByUid.get(cel.memberUid) : null;
    const u = cel.memberUid ? userByUid.get(cel.memberUid) : null;
    const rawPhone = String(b?.phoneNumber || u?.phoneNumber || "").replace(/\D/g, "");
    const phone = rawPhone.length === 10 ? `91${rawPhone}` : rawPhone;
    const isAnniv = cel.type === "WEDDING_ANNIVERSARY";
    const text = tamil
      ? isAnniv
        ? `💍 அன்பான ${cel.memberName}, GRACE AG சபைக் குடும்பத்தின் இனிய திருமண நாள் நல்வாழ்த்துக்கள்! கர்த்தர் உங்களை ஆசீர்வதிப்பாராக! 🙏`
        : `🎂 அன்பான ${cel.memberName}, GRACE AG சபைக் குடும்பத்தின் இனிய பிறந்தநாள் நல்வாழ்த்துக்கள்! 'கர்த்தர் உன்னை ஆசீர்வதித்து, உன்னைக் காக்கக்கடவர்' — எண்ணாகமம் 6:24. 🙏`
      : isAnniv
      ? `💍 Happy Wedding Anniversary ${cel.memberName}! Warm wishes from the GRACE AG Church Family! May God bless your home abundantly. 🙏`
      : `🎂 Happy Birthday ${cel.memberName}! Warm birthday wishes from the GRACE AG Church Family! 'The LORD bless you and keep you' — Numbers 6:24. 🙏`;
    return phone
      ? `https://wa.me/${phone}?text=${encodeURIComponent(text)}`
      : `https://wa.me/?text=${encodeURIComponent(text)}`;
  };

  const todayCards = todayList
    .map((c) => {
      const isAnniv = c.type === "WEDDING_ANNIVERSARY";
      const wishes = Array.isArray(c.recentWishes) ? c.recentWishes.slice(0, 3) : [];
      return `
        <div class="card card-hero stack-sm">
          <div class="row-between">
            <div class="member-cell">
              ${renderAvatar(c.memberName, c.profilePhotoUrl)}
              <div>
                <h3 class="card-title" style="margin:0;">${isAnniv ? "💍" : "🎂"} ${esc(c.memberName)}</h3>
                <div class="muted">${
                  isAnniv
                    ? `Wedding Anniversary wishes from GRACE AG Church Family to ${esc(c.memberName)}!`
                    : `Birthday wishes from GRACE AG Church Family to ${esc(c.memberName)}!`
                }</div>
              </div>
            </div>
            <span class="badge badge-gold">TODAY • 🙏 ${Number(c.wishCount || 0)} Wishes</span>
          </div>
          ${
            wishes.length > 0
              ? `<div class="stack-sm">${wishes
                  .map(
                    (w) =>
                      `<div class="muted" style="font-style:italic;">“${esc(w.message)}” — <strong>${esc(w.senderName)}</strong></div>`
                  )
                  .join("")}</div>`
              : `<div class="muted">Be the first to post a pastoral blessing to the church family card!</div>`
          }
          <div class="row-gap">
            <button class="btn btn-gold btn-sm" data-wish-cel="${esc(c.celebrationId)}" type="button">🙏 Post Church Blessing</button>
            <a class="btn btn-outline btn-sm" href="${whatsappUrlFor(c, false)}" target="_blank" rel="noopener">WhatsApp (EN)</a>
            <a class="btn btn-outline btn-sm" href="${whatsappUrlFor(c, true)}" target="_blank" rel="noopener">WhatsApp (தமிழ்)</a>
          </div>
        </div>
      `;
    })
    .join("");

  const weekRows = weekList
    .map((c) => {
      const d = daysUntilMonthDay(c.monthDay);
      const badge =
        d === 0
          ? `<span class="badge badge-gold">TODAY</span>`
          : d === 1
          ? `<span class="badge badge-blue">Tomorrow</span>`
          : `<span class="badge badge-blue">In ${d} days</span>`;
      const isAnniv = c.type === "WEDDING_ANNIVERSARY";
      return `
        <div class="switch-row">
          <div class="member-cell">
            ${renderAvatar(c.memberName, c.profilePhotoUrl)}
            <div>
              <strong>${isAnniv ? "💍" : "🎂"} ${esc(c.memberName)}</strong>
              <div class="muted">${esc(c.displayDate)} • 🙏 ${Number(c.wishCount || 0)} church wishes</div>
            </div>
          </div>
          <div class="row-gap">
            ${badge}
            <button class="btn btn-primary btn-sm" data-wish-cel="${esc(c.celebrationId)}" type="button">Wish</button>
            <a class="btn btn-outline btn-sm" href="${whatsappUrlFor(c, false)}" target="_blank" rel="noopener">WhatsApp</a>
          </div>
        </div>
      `;
    })
    .join("");

  const allRows = celebrations
    .map((c) => {
      const d = daysUntilMonthDay(c.monthDay);
      const when = d === 0 ? "TODAY" : d === 1 ? "Tomorrow" : `In ${d} days`;
      return `
        <tr>
          <td>
            <div class="member-cell">
              ${renderAvatar(c.memberName, c.profilePhotoUrl)}
              <strong>${esc(c.memberName)}</strong>
            </div>
          </td>
          <td>${c.type === "WEDDING_ANNIVERSARY" ? "💍 Anniversary" : "🎂 Birthday"}</td>
          <td><strong>${esc(c.displayDate)}</strong> <span class="muted">(${when})</span></td>
          <td>🙏 ${Number(c.wishCount || 0)}</td>
          <td>
            <div class="row-gap">
              <button class="btn btn-primary btn-sm" data-wish-cel="${esc(c.celebrationId)}" type="button">Send Wish</button>
              <a class="btn btn-outline btn-sm" href="${whatsappUrlFor(c, false)}" target="_blank" rel="noopener">WhatsApp</a>
              <button class="btn btn-danger btn-sm" data-delete-cel="${esc(c.celebrationId)}" type="button">Delete</button>
            </div>
          </td>
        </tr>
      `;
    })
    .join("");

  const memberOptions = state.believers
    .map(
      (b) =>
        `<option value="${esc(b.uid)}" data-name="${esc(b.fullName || "")}" data-dob="${esc(b.dateOfBirth || "")}" data-photo="${esc(b.profilePhotoUrl || "")}">${esc(b.fullName || b.uid)}${b.dateOfBirth ? ` (${esc(b.dateOfBirth)})` : ""}</option>`
    )
    .join("");

  container.innerHTML = `
    <div class="toolbar">
      <p class="muted" style="margin:0;">
        All church members see today's birthday wishes on their home screen and receive a birthday notification alert. Pastors &amp; Admins receive this 7-day weekly reminder.
      </p>
      <button id="btn-sync-member-dobs" class="btn btn-outline btn-sm" type="button">↻ Sync Existing Member DOBs</button>
    </div>

    ${
      todayCards
        ? `<div class="stack-md" style="margin-bottom:20px;">${todayCards}</div>`
        : ""
    }

    <div class="grid-2" style="margin-bottom:20px;">
      <section class="card stack-sm">
        <div class="row-between">
          <div>
            <h3 class="card-title">🗓️ This Week's Birthday Reminder (Next 7 Days)</h3>
            <p class="muted" style="margin:0;">Pastor &amp; Super Admin weekly preparation list</p>
          </div>
          <span class="badge badge-gold">${weekList.length} Upcoming</span>
        </div>
        <div class="stack-sm">
          ${weekRows || `<div class="empty-state">No birthdays or anniversaries in the next 7 days.</div>`}
        </div>
      </section>

      <section class="card">
        <h3 class="card-title" style="margin-bottom:14px;">Add Member Birthday / Anniversary</h3>
        <form id="celebration-form" class="stack-sm">
          <label class="field">
            <span>Link Registered Believer (optional)</span>
            <select id="cel-member-select" name="memberUid">
              <option value="">— Enter manually —</option>
              ${memberOptions}
            </select>
          </label>
          <label class="field">
            <span>Celebration Type</span>
            <select name="type">
              <option value="BIRTHDAY">🎂 Birthday</option>
              <option value="WEDDING_ANNIVERSARY">💍 Wedding Anniversary</option>
            </select>
          </label>
          <label class="field">
            <span>Member / Couple Name *</span>
            <input id="cel-member-name" name="memberName" required placeholder="Enter member or couple name" maxlength="150" />
          </label>
          <label class="field">
            <span>Date * (birth year is kept private and never shown)</span>
            <input id="cel-raw-date" name="rawDate" required placeholder="DD/MM/YYYY or 19 Nov" />
          </label>
          <button class="btn btn-primary btn-lg" type="submit">Save Birthday / Celebration</button>
        </form>
      </section>
    </div>

    <div class="table-wrap">
      <table>
        <thead>
          <tr>
            <th>Member</th>
            <th>Type</th>
            <th>Celebration Date</th>
            <th>Church Wishes</th>
            <th>Actions</th>
          </tr>
        </thead>
        <tbody>
          ${allRows || `<tr><td colspan="5" class="empty-state">No birthdays saved yet. Add one above or click Sync Existing Member DOBs.</td></tr>`}
        </tbody>
      </table>
    </div>
  `;

  container.querySelector("#btn-sync-member-dobs")?.addEventListener("click", () => {
    actions.syncAllBelieverBirthdays();
  });

  const memberSelect = container.querySelector("#cel-member-select");
  memberSelect?.addEventListener("change", (e) => {
    const opt = e.target.selectedOptions[0];
    if (!opt || !opt.value) return;
    const nameInput = container.querySelector("#cel-member-name");
    const dateInput = container.querySelector("#cel-raw-date");
    if (nameInput && opt.dataset.name) nameInput.value = opt.dataset.name;
    if (dateInput && opt.dataset.dob) dateInput.value = opt.dataset.dob;
  });

  container.querySelector("#celebration-form")?.addEventListener("submit", async (e) => {
    e.preventDefault();
    const fd = new FormData(e.target);
    const selectedOpt = memberSelect?.selectedOptions?.[0];
    const ok = await actions.saveCelebration({
      memberUid: fd.get("memberUid") || "",
      memberName: fd.get("memberName"),
      rawDate: fd.get("rawDate"),
      type: fd.get("type"),
      profilePhotoUrl: selectedOpt?.dataset?.photo || ""
    });
    if (ok) e.target.reset();
  });

  container.querySelectorAll("[data-wish-cel]").forEach((btn) => {
    btn.addEventListener("click", () => {
      const target = celebrations.find((c) => c.celebrationId === btn.dataset.wishCel);
      if (!target) return;
      const defaultMsg =
        target.type === "WEDDING_ANNIVERSARY"
          ? `Happy Wedding Anniversary ${target.memberName}! May God's grace and love bless your home! — GRACE AG Church Family 🙏`
          : `Happy Birthday ${target.memberName}! Warm birthday wishes & blessings from the GRACE AG Church Family! 🙏`;
      openModal(
        `🎂 Post Church Family Wish for ${target.memberName}`,
        `
        <form id="modal-wish-form" class="stack-sm">
          <label class="field">
            <span>Blessing / Birthday Wish (visible to all church members)</span>
            <textarea name="message" required rows="3" maxlength="280">${esc(defaultMsg)}</textarea>
          </label>
          <div class="row-gap" style="justify-content:flex-end;margin-top:8px;">
            <button class="btn btn-outline" type="button" id="cancel-wish-modal">Cancel</button>
            <button class="btn btn-primary" type="submit">Post Wish</button>
          </div>
        </form>
        `,
        (body) => {
          body.querySelector("#cancel-wish-modal")?.addEventListener("click", closeModal);
          body.querySelector("#modal-wish-form")?.addEventListener("submit", async (ev) => {
            ev.preventDefault();
            const fd = new FormData(ev.target);
            const ok = await actions.sendBirthdayWish(target.celebrationId, fd.get("message"));
            if (ok) closeModal();
          });
        }
      );
    });
  });

  container.querySelectorAll("[data-delete-cel]").forEach((btn) => {
    btn.addEventListener("click", () => {
      if (confirm("Remove this birthday / celebration?")) {
        actions.deleteCelebration(btn.dataset.deleteCel);
      }
    });
  });
}
