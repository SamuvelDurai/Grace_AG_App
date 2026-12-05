import {
  compressImageFileToDataUri,
  esc,
  fallbackDriveImageUrl,
  formatCurrency,
  hasAttachmentImage,
  openImageLightbox,
  openModal,
  closeModal,
  renderAvatar,
  resolvePhotoUrl,
  showToast,
  statusBadge
} from "./utils.js";
import { resolveActiveDailyVerse } from "./verses-catalog.js";
import {
  currentMonthKey,
  daysUntilMonthDay,
  monthYearFromKey,
  resolveSubMonthKey
} from "./views-pastor.js";

const VOLUNTEER_GROUPS = [
  "Worship & Choir",
  "Youth Ministry",
  "Sunday School",
  "Women's Fellowship",
  "Men's Fellowship",
  "Prayer & Intercession",
  "Outreach & Evangelism",
  "Media & Tech",
  "Ushering & Hospitality",
  "Area Care Cell"
];

function isTamil(state) {
  return state.ui?.lang === "ta";
}

function t(state, en, ta) {
  return isTamil(state) && ta ? ta : en;
}

function detectIosSafariPrompt() {
  if (typeof window === "undefined" || typeof navigator === "undefined") return false;
  if (localStorage.getItem("grace_ag_ios_hint_dismissed") === "1") return false;
  const ua = navigator.userAgent || "";
  const isIos = /iPad|iPhone|iPod/.test(ua) || (navigator.platform === "MacIntel" && navigator.maxTouchPoints > 1);
  const isStandalone = window.matchMedia?.("(display-mode: standalone)").matches || window.navigator.standalone === true;
  return isIos && !isStandalone;
}

function renderBelieverPosterHtml(imageUrl, title) {
  if (!hasAttachmentImage(imageUrl)) return "";
  const fallback = fallbackDriveImageUrl(imageUrl);
  return `
    <div class="believer-poster-wrap" data-zoom-img="${esc(imageUrl)}" data-zoom-title="${esc(title || "Poster")}">
      <img src="${esc(imageUrl)}" alt="${esc(title || "Church attachment")}"
           ${fallback ? `onerror="if(!this.dataset.fb){this.dataset.fb='1';this.src='${esc(fallback)}';}"` : ""} />
      <span class="poster-zoom-pill">🔍 Tap to Zoom</span>
    </div>
  `;
}

function bindPosterZooms(container) {
  container.querySelectorAll("[data-zoom-img]").forEach((el) => {
    el.addEventListener("click", () => {
      openImageLightbox(el.dataset.zoomImg, el.dataset.zoomTitle || "Poster");
    });
  });
}

function effectiveSubStatus(sub) {
  const raw = String(sub.status || "PENDING").toUpperCase();
  if (raw === "PAID" || raw === "WAIVED" || raw === "PENDING_VERIFICATION") return raw;
  const subKey = resolveSubMonthKey(sub);
  const curKey = currentMonthKey();
  if (subKey && subKey < curKey) return "OVERDUE";
  if (subKey && subKey === curKey && new Date().getDate() > 10) return "OVERDUE";
  return raw;
}

function summarizeBelieverDues(state) {
  const subs = state.believerSubscriptions || [];
  const curKey = currentMonthKey();
  const curLabel = monthYearFromKey(curKey);
  const configuredAmount = Number(state.churchConfig?.monthlyDuesAmount || 500);
  const curSub = subs.find((s) => resolveSubMonthKey(s) === curKey) || null;
  const unpaidPast = subs.filter((s) => {
    const k = resolveSubMonthKey(s);
    const st = effectiveSubStatus(s);
    return k && k < curKey && (st === "PENDING" || st === "OVERDUE");
  });
  let totalDue = unpaidPast.reduce((acc, s) => acc + Number(s.amountDue || configuredAmount), 0);
  const curEffective = curSub ? effectiveSubStatus(curSub) : (new Date().getDate() > 10 ? "OVERDUE" : "PENDING");
  if (!curSub) {
    totalDue += configuredAmount;
  } else if (curEffective === "PENDING" || curEffective === "OVERDUE") {
    totalDue += Number(curSub.amountDue || configuredAmount);
  }
  return {
    curKey,
    curLabel,
    curSub,
    curEffective,
    unpaidPast,
    totalDue,
    configuredAmount
  };
}

export function renderBelieverOnboardingView(container, state, actions) {
  const profile = state.currentUserProfile || {};
  const member = state.believerMember || null;
  const status = String(profile.accountStatus || "PENDING").toUpperCase();
  const churchName = state.churchConfig?.name || "GRACE AG";

  if (status === "SUSPENDED" || status === "REJECTED") {
    container.innerHTML = `
      <div class="believer-shell-card">
        <div class="card">
          <div class="card-body stack" style="text-align:center;padding:28px 20px;">
            <div style="font-size:40px;">⛪</div>
            <h2 style="margin:0;color:var(--navy-950);">${status === "SUSPENDED" ? "Account Suspended" : "Membership Application Declined"}</h2>
            <p class="muted" style="margin:0;">
              Please contact the ${esc(churchName)} pastoral office for assistance with your membership status.
            </p>
            ${state.churchConfig?.phone ? `<p style="margin:0;font-weight:700;">📞 ${esc(state.churchConfig.phone)}</p>` : ""}
            <button id="btn-onboard-signout" class="btn btn-outline btn-full" type="button">Sign Out</button>
          </div>
        </div>
      </div>
    `;
    container.querySelector("#btn-onboard-signout")?.addEventListener("click", () => actions.signOutNow());
    return;
  }

  const alreadySubmitted = Boolean(profile.profileCompleted || member?.fullName);
  if (alreadySubmitted) {
    container.innerHTML = `
      <div class="believer-shell-card">
        <div class="card card-hero">
          <div class="card-body stack-sm" style="text-align:center;padding:28px 20px;">
            <div style="font-size:42px;">🙏</div>
            <h2 style="margin:0;color:var(--white);">${t(state, "Application Under Review", "விண்ணப்பம் பரிசீலனையில் உள்ளது")}</h2>
            <p style="margin:0;color:rgba(255,255,255,0.88);font-size:14px;">
              ${t(
                state,
                `Thank you, ${profile.displayName || member?.fullName || "Believer"}. Your Pastor at ${churchName} will review and approve your membership shortly.`,
                `நன்றி, ${profile.displayName || member?.fullName || "விசுவாசி"}. உங்கள் போதகர் விரைவில் உங்கள் உறுப்பினர் விண்ணப்பத்தை அங்கீகரிப்பார்.`
              )}
            </p>
            <div style="margin-top:8px;">${statusBadge("PENDING")}</div>
          </div>
        </div>

        <div class="card" style="margin-top:16px;">
          <div class="card-body stack-sm">
            <div style="font-weight:700;color:var(--navy-950);">Submitted Details</div>
            <div class="kv-row"><span class="muted">Name</span><strong>${esc(member?.fullName || profile.displayName || "—")}</strong></div>
            <div class="kv-row"><span class="muted">Phone</span><strong>${esc(member?.phoneNumber || profile.phoneNumber || "—")}</strong></div>
            <div class="kv-row"><span class="muted">Email</span><strong>${esc(profile.email || "—")}</strong></div>
            ${member?.membershipId ? `<div class="kv-row"><span class="muted">Membership ID</span><strong>${esc(member.membershipId)}</strong></div>` : ""}
            <div class="row-gap" style="margin-top:10px;">
              <button id="btn-onboard-refresh" class="btn btn-primary" style="flex:1;" type="button">Check Approval Status</button>
              <button id="btn-onboard-signout" class="btn btn-outline" type="button">Sign Out</button>
            </div>
          </div>
        </div>
      </div>
    `;
    container.querySelector("#btn-onboard-refresh")?.addEventListener("click", () => actions.refreshCurrentUser());
    container.querySelector("#btn-onboard-signout")?.addEventListener("click", () => actions.signOutNow());
    return;
  }


  container.innerHTML = `
    <div class="believer-shell-card" style="max-width:640px;">
      <div class="card">
        <div class="card-header">
          <div>
            <h3>${t(state, "Complete Believer Registration", "விசுவாசி பதிவு படிவம்")}</h3>
            <p class="muted" style="margin:4px 0 0;font-size:13px;">
              ${t(state, `Join ${churchName} by completing your membership profile below.`, `${churchName} சபையில் இணைய உங்கள் விவரங்களை உள்ளிடவும்.`)}
            </p>
          </div>
        </div>
        <div class="card-body">
          <form id="believer-register-form" class="stack">
            <!-- 1. Profile Photo & Personal Info -->
            <div style="font-weight:800;color:var(--navy-950);font-size:14.5px;border-bottom:1px solid var(--border);padding-bottom:6px;">
              1. Personal &amp; Residential Information
            </div>
            <div style="display:flex;align-items:center;gap:14px;padding:10px 12px;border:1px solid var(--border);border-radius:12px;background:#f8fbff;">
              <div id="reg-photo-preview">${renderAvatar(profile.displayName || "Member", profile.photoUrl || "")}</div>
              <label class="field" style="flex:1;margin:0;">
                <span>Profile Photo (Camera / iPhone Photos)</span>
                <input id="reg-photo-file" type="file" accept="image/*" />
              </label>
            </div>
            <label class="field">
              <span>Full Name *</span>
              <input name="fullName" required value="${esc(profile.displayName || "")}" placeholder="Enter your full name" />
            </label>
            <div class="grid-2">
              <label class="field">
                <span>Mobile Number *</span>
                <input name="phoneNumber" type="tel" required value="${esc(profile.phoneNumber || "")}" placeholder="10-digit mobile number" />
              </label>
              <label class="field">
                <span>Email (Optional)</span>
                <input name="email" type="email" value="${esc(profile.email || "")}" placeholder="Email address" />
              </label>
            </div>
            <div class="grid-2">
              <label class="field">
                <span>Gender *</span>
                <select name="gender" required>
                  <option value="Male">Male</option>
                  <option value="Female">Female</option>
                </select>
              </label>
              <label class="field">
                <span>Date of Birth (DD/MM/YYYY) *</span>
                <input name="dateOfBirth" required placeholder="DD/MM/YYYY" />
              </label>
            </div>
            <label class="field">
              <span>Occupation / Profession *</span>
              <input name="occupation" required placeholder="Enter your occupation or profession" />
            </label>
            <label class="field">
              <span>Full Residential Address *</span>
              <textarea name="address" required placeholder="Door no, street, area, city & state"></textarea>
            </label>
            <label class="field">
              <span>Pincode (6 digits) *</span>
              <input name="pincode" required inputmode="numeric" pattern="[0-9]{6}" maxlength="6" placeholder="600001" />
            </label>

            <!-- 2. Marital Status & Children -->
            <div style="font-weight:800;color:var(--navy-950);font-size:14.5px;border-bottom:1px solid var(--border);padding-bottom:6px;margin-top:6px;">
              2. Marital Status &amp; Children
            </div>
            <label class="field">
              <span>Are you married? *</span>
              <select id="reg-marital-status" name="maritalStatus" required>
                <option value="SINGLE">Single (No)</option>
                <option value="MARRIED">Married (Yes)</option>
                <option value="WIDOWED">Widowed</option>
              </select>
            </label>

            <div id="reg-spouse-section" class="stack-sm" style="display:none;">
              <div class="grid-2">
                <label class="field">
                  <span>Spouse Full Name *</span>
                  <input id="reg-spouse-name" name="spouseName" placeholder="Enter spouse's full name" />
                </label>
                <label class="field">
                  <span>Wedding Anniversary (Optional)</span>
                  <input name="weddingAnniversary" placeholder="DD/MM/YYYY" />
                </label>
              </div>
            </div>

            <div id="reg-children-wrapper" class="stack-sm" style="display:none;">
              <label class="field">
                <span>How many children do you have?</span>
                <select id="reg-children-count" name="childrenCount">
                  ${[0, 1, 2, 3, 4, 5, 6, 7, 8].map((n) => `<option value="${n}">${n}</option>`).join("")}
                </select>
              </label>
              <div id="reg-children-rows" class="stack-sm"></div>
            </div>

            <!-- 3. Parents' Details -->
            <div style="font-weight:800;color:var(--navy-950);font-size:14.5px;border-bottom:1px solid var(--border);padding-bottom:6px;margin-top:6px;">
              3. Parents' Details
            </div>
            <div class="grid-2">
              <label class="field">
                <span>Father's Full Name</span>
                <input name="fatherName" placeholder="Father's name" />
              </label>
              <label class="field">
                <span>Mother's Full Name</span>
                <input name="motherName" placeholder="Mother's name" />
              </label>
            </div>
            <label class="field">
              <span>Parents' Contact Number (Optional)</span>
              <input name="parentsPhone" type="tel" placeholder="Mobile number" />
            </label>

            <!-- 4. Baptism Details -->
            <div style="font-weight:800;color:var(--navy-950);font-size:14.5px;border-bottom:1px solid var(--border);padding-bottom:6px;margin-top:6px;">
              4. Baptism Details
            </div>
            <label class="field">
              <span>Water Baptism Status *</span>
              <select id="reg-baptism-status" name="baptismStatus">
                <option value="BAPTIZED">Water Baptized</option>
                <option value="NOT_BAPTIZED" selected>Not Yet Baptized</option>
                <option value="PENDING">Requested Baptism</option>
              </select>
            </label>
            <div id="reg-baptism-details" class="stack-sm" style="display:none;">
              <div class="grid-2">
                <label class="field">
                  <span>Baptism Date (Optional)</span>
                  <input name="baptismDate" placeholder="DD/MM/YYYY" />
                </label>
                <label class="field">
                  <span>Baptized By Pastor (Optional)</span>
                  <input name="baptizedBy" placeholder="Pastor's name" />
                </label>
              </div>
              <label class="field">
                <span>Baptism Church / Place (Optional)</span>
                <input name="baptismPlace" placeholder="Church or location" />
              </label>
            </div>
            <label class="checkbox-row">
              <input name="holySpiritBaptized" type="checkbox" />
              <span>Baptized in the Holy Spirit</span>
            </label>

            <!-- 5. Fellowship & Volunteer Groups -->
            <div style="font-weight:800;color:var(--navy-950);font-size:14.5px;border-bottom:1px solid var(--border);padding-bottom:6px;margin-top:6px;">
              5. Fellowship &amp; Groups You Volunteer to Join
            </div>
            <div style="display:grid;grid-template-columns:repeat(auto-fill,minmax(160px,1fr));gap:8px;">
              ${VOLUNTEER_GROUPS.map((grp) => `
                <label class="checkbox-row" style="padding:8px 10px;border:1px solid var(--border);border-radius:10px;background:#fff;">
                  <input name="volunteeredGroups" type="checkbox" value="${esc(grp)}" />
                  <span style="font-size:13px;">${esc(grp)}</span>
                </label>
              `).join("")}
            </div>
            <label class="field">
              <span>Family / Household Name (Optional)</span>
              <input name="familyName" placeholder="Optional household name" />
            </label>

            <!-- 6. Church Doctrine & Tithe / Offering Commitments -->
            <div style="font-weight:800;color:var(--navy-950);font-size:14.5px;border-bottom:1px solid var(--border);padding-bottom:6px;margin-top:6px;">
              6. Church Doctrine &amp; Stewardship Commitments
            </div>
            <label class="checkbox-row" style="padding:10px;border:1px solid var(--border);border-radius:10px;background:#f8fbff;align-items:flex-start;">
              <input name="acceptedChurchDoctrine" type="checkbox" required />
              <span style="font-size:13px;"><strong>Church Doctrine Acceptance *</strong> — I accept the GRACE AG / Assemblies of God Church Doctrine and Statement of Fundamental Truths.</span>
            </label>
            <label class="checkbox-row" style="padding:10px;border:1px solid var(--border);border-radius:10px;background:#f8fbff;align-items:flex-start;">
              <input name="acceptedChurchDiscipline" type="checkbox" required />
              <span style="font-size:13px;"><strong>Worship Fellowship &amp; Discipline *</strong> — I commit to regular worship fellowship and pastoral accountability.</span>
            </label>
            <label class="checkbox-row" style="padding:10px;border:1px solid var(--border);border-radius:10px;background:#f8fbff;align-items:flex-start;">
              <input name="committedToTitheOffering" type="checkbox" required />
              <span style="font-size:13px;"><strong>Tithe &amp; Offering Commitment *</strong> — I commit to faithfully honoring the Lord through Tithes (10%) and Freewill Offerings.</span>
            </label>
            <label class="checkbox-row" style="padding:10px;border:1px solid var(--border);border-radius:10px;background:#f8fbff;align-items:flex-start;">
              <input name="committedToMonthlyDues" type="checkbox" checked />
              <span style="font-size:13px;"><strong>Monthly Family Subscription Support</strong> — I agree to support the church through Monthly Family Subscription dues.</span>
            </label>

            <div class="row-gap" style="margin-top:6px;">
              <button class="btn btn-primary btn-lg" style="flex:1;" type="submit">Submit for Pastor Approval</button>
              <button id="btn-onboard-signout" class="btn btn-outline btn-lg" type="button">Sign Out</button>
            </div>
          </form>
        </div>
      </div>
    </div>
  `;

  let uploadedPhotoDataUri = profile.photoUrl || "";
  const photoPreviewEl = container.querySelector("#reg-photo-preview");
  container.querySelector("#reg-photo-file")?.addEventListener("change", async (e) => {
    const file = e.target.files?.[0];
    if (!file) return;
    try {
      showToast("Compressing profile photo...", "info");
      uploadedPhotoDataUri = await compressImageFileToDataUri(file, 512, 180000);
      if (photoPreviewEl) {
        photoPreviewEl.innerHTML = renderAvatar(profile.displayName || "Member", uploadedPhotoDataUri);
      }
      showToast("Profile photo ready!", "success");
    } catch {
      showToast("Could not process selected photo.", "error");
    }
  });

  const maritalSelect = container.querySelector("#reg-marital-status");
  const spouseSection = container.querySelector("#reg-spouse-section");
  const spouseInput = container.querySelector("#reg-spouse-name");
  const childrenWrapper = container.querySelector("#reg-children-wrapper");
  const childrenCountSelect = container.querySelector("#reg-children-count");
  const childrenRowsEl = container.querySelector("#reg-children-rows");

  const renderChildRows = () => {
    const count = Number(childrenCountSelect?.value || 0);
    if (!childrenRowsEl) return;
    const prev = Array.from(childrenRowsEl.querySelectorAll("[data-child-idx]")).map((card) => ({
      name: card.querySelector("[data-child-name]")?.value || "",
      gender: card.querySelector("[data-child-gender]")?.value || "Male",
      dob: card.querySelector("[data-child-dob]")?.value || ""
    }));
    childrenRowsEl.innerHTML = Array.from({ length: count }, (_, idx) => {
      const existing = prev[idx] || { name: "", gender: "Male", dob: "" };
      return `
        <div data-child-idx="${idx}" style="padding:12px;border:1px solid var(--border);border-radius:12px;background:#f8fbff;" class="stack-sm">
          <div style="font-weight:700;font-size:13px;color:var(--navy-950);">Child ${idx + 1} Details</div>
          <label class="field">
            <span>Child ${idx + 1} Full Name *</span>
            <input data-child-name name="child_${idx}_name" required value="${esc(existing.name)}" placeholder="Enter child's full name" />
          </label>
          <div class="grid-2">
            <label class="field">
              <span>Gender *</span>
              <select data-child-gender name="child_${idx}_gender" required>
                <option value="Male" ${existing.gender === "Male" ? "selected" : ""}>Male</option>
                <option value="Female" ${existing.gender === "Female" ? "selected" : ""}>Female</option>
              </select>
            </label>
            <label class="field">
              <span>Date of Birth (DD/MM/YYYY) *</span>
              <input data-child-dob name="child_${idx}_dob" required value="${esc(existing.dob)}" placeholder="DD/MM/YYYY" />
            </label>
          </div>
        </div>
      `;
    }).join("");
  };

  const syncMaritalVisibility = () => {
    const val = maritalSelect?.value || "SINGLE";
    const isMarried = val === "MARRIED";
    const canHaveChildren = val === "MARRIED" || val === "WIDOWED";
    if (spouseSection) spouseSection.style.display = isMarried ? "flex" : "none";
    if (spouseInput) spouseInput.required = isMarried;
    if (childrenWrapper) childrenWrapper.style.display = canHaveChildren ? "flex" : "none";
    if (!canHaveChildren && childrenCountSelect) {
      childrenCountSelect.value = "0";
    }
    renderChildRows();
  };

  maritalSelect?.addEventListener("change", syncMaritalVisibility);
  childrenCountSelect?.addEventListener("change", renderChildRows);

  const baptismSelect = container.querySelector("#reg-baptism-status");
  const baptismDetailsEl = container.querySelector("#reg-baptism-details");
  baptismSelect?.addEventListener("change", () => {
    if (baptismDetailsEl) {
      baptismDetailsEl.style.display = baptismSelect.value === "BAPTIZED" ? "flex" : "none";
    }
  });

  container.querySelector("#btn-onboard-signout")?.addEventListener("click", () => actions.signOutNow());
  container.querySelector("#believer-register-form")?.addEventListener("submit", async (e) => {
    e.preventDefault();
    const btn = e.target.querySelector("button[type='submit']");
    if (btn) btn.disabled = true;
    const fd = new FormData(e.target);
    const maritalStatus = String(fd.get("maritalStatus") || "SINGLE");
    const childrenCount = maritalStatus === "SINGLE" ? 0 : Number(fd.get("childrenCount") || 0);
    const children = [];
    for (let i = 0; i < childrenCount; i++) {
      children.push({
        id: `child_${i + 1}`,
        name: String(fd.get(`child_${i}_name`) || "").trim(),
        gender: String(fd.get(`child_${i}_gender`) || "").trim(),
        dateOfBirth: String(fd.get(`child_${i}_dob`) || "").trim()
      });
    }
    const volunteeredGroups = fd.getAll("volunteeredGroups").map((v) => String(v).trim()).filter(Boolean);
    const ok = await actions.submitBelieverRegistration({
      fullName: fd.get("fullName"),
      phoneNumber: fd.get("phoneNumber"),
      email: fd.get("email"),
      gender: fd.get("gender"),
      dateOfBirth: fd.get("dateOfBirth"),
      occupation: fd.get("occupation"),
      address: fd.get("address"),
      pincode: fd.get("pincode"),
      maritalStatus,
      spouseName: maritalStatus === "MARRIED" ? fd.get("spouseName") : "",
      weddingAnniversary: maritalStatus === "MARRIED" ? fd.get("weddingAnniversary") : "",
      childrenCount,
      children,
      fatherName: fd.get("fatherName"),
      motherName: fd.get("motherName"),
      parentsPhone: fd.get("parentsPhone"),
      baptismStatus: fd.get("baptismStatus"),
      baptismDate: fd.get("baptismDate"),
      baptismPlace: fd.get("baptismPlace"),
      baptizedBy: fd.get("baptizedBy"),
      holySpiritBaptized: fd.get("holySpiritBaptized") === "on",
      acceptedChurchDoctrine: fd.get("acceptedChurchDoctrine") === "on",
      acceptedChurchDiscipline: fd.get("acceptedChurchDiscipline") === "on",
      committedToTitheOffering: fd.get("committedToTitheOffering") === "on",
      committedToMonthlyDues: fd.get("committedToMonthlyDues") === "on",
      volunteeredGroups,
      familyName: fd.get("familyName"),
      profilePhotoUrl: uploadedPhotoDataUri
    });
    if (!ok && btn) btn.disabled = false;
  });
}

export function renderBelieverHomeView(container, state, actions) {
  const profile = state.currentUserProfile || {};
  const member = state.believerMember || {};
  const church = state.churchConfig || {};
  const uid = profile.uid || "";
  const displayName = member.fullName || profile.displayName || "Believer";
  const resolvedVerse = resolveActiveDailyVerse(state.verses, state.dailyVerseConfig);
  const verse = resolvedVerse.verse;
  const dues = summarizeBelieverDues(state);
  const showIosHint = detectIosSafariPrompt();

  const upcomingCelebrations = (state.celebrations || [])
    .map((c) => ({ ...c, daysAway: daysUntilMonthDay(c.monthDay) }))
    .filter((c) => c.daysAway >= 0 && c.daysAway <= 14)
    .sort((a, b) => a.daysAway - b.daysAway)
    .slice(0, 6);

  const recentAnnouncements = (state.announcements || []).slice(0, 12);

  container.innerHTML = `
    <div class="believer-page stack">
      ${showIosHint ? `
        <div id="ios-install-banner" class="ios-install-banner">
          <div style="flex:1;">
            <div style="font-weight:800;font-size:13.5px;color:var(--navy-950);">📲 Install GRACE AG on your iPhone</div>
            <div style="font-size:12.5px;color:var(--ink-700);margin-top:2px;">
              Tap the Safari <strong>Share</strong> icon (⬆️) at the bottom, then choose <strong>Add to Home Screen</strong>.
            </div>
          </div>
          <button id="btn-dismiss-ios-hint" class="icon-btn" type="button" aria-label="Dismiss">✕</button>
        </div>
      ` : ""}

      <!-- Welcome & Quick Actions -->
      <div class="believer-welcome-row">
        <div class="member-cell">
          ${renderAvatar(displayName, resolvePhotoUrl(member.profilePhotoUrl, profile.photoUrl))}
          <div>
            <div class="muted" style="font-size:12px;">${t(state, "Peace be with you,", "கர்த்தருக்குள் சமாதானம்,")}</div>
            <div style="font-size:18px;font-weight:800;color:var(--navy-950);">${esc(displayName)}</div>
          </div>
        </div>
        <button id="btn-home-lang" class="btn btn-outline btn-sm" type="button">
          ${isTamil(state) ? "EN" : "தமிழ்"}
        </button>
      </div>

      <!-- Quick Action Grid -->
      <div class="believer-quick-grid">
        <button class="quick-tile" data-bnav="b-giving" type="button">
          <span class="quick-icon">₹</span>
          <span>${t(state, "Give / Dues", "காணிக்கை")}</span>
        </button>
        <button class="quick-tile" data-bnav="b-prayer" type="button">
          <span class="quick-icon">🙏</span>
          <span>${t(state, "Prayer", "ஜெபம்")}</span>
        </button>
        <button class="quick-tile" data-bnav="b-events" type="button">
          <span class="quick-icon">📅</span>
          <span>${t(state, "Events", "நிகழ்வுகள்")}</span>
        </button>
        <button class="quick-tile" data-bnav="b-profile" type="button">
          <span class="quick-icon">🪪</span>
          <span>${t(state, "ID Card", "அடையாள அட்டை")}</span>
        </button>
      </div>

      <!-- Household Dues Snapshot -->
      <div class="card">
        <div class="card-body" style="display:flex;align-items:center;justify-content:space-between;gap:12px;flex-wrap:wrap;">
          <div>
            <div class="muted" style="font-size:12px;font-weight:700;text-transform:uppercase;">
              ${t(state, `Monthly Dues • ${dues.curLabel}`, `மாதாந்திர சந்தா • ${dues.curLabel}`)}
            </div>
            <div style="display:flex;align-items:center;gap:8px;margin-top:4px;flex-wrap:wrap;">
              ${statusBadge(dues.curEffective)}
              ${dues.totalDue > 0
                ? `<span style="font-weight:800;color:var(--rose-700);font-size:14px;">Outstanding: ${formatCurrency(dues.totalDue)}</span>`
                : `<span style="font-weight:700;color:var(--emerald-700);font-size:13px;">All caught up!</span>`
              }
            </div>
          </div>
          <button class="btn ${dues.totalDue > 0 ? "btn-primary" : "btn-outline"} btn-sm" data-bnav="b-giving" type="button">
            ${dues.totalDue > 0 ? t(state, "Pay / Submit Proof", "செலுத்தவும்") : t(state, "View History", "வரலாறு")}
          </button>
        </div>
      </div>

      <!-- Daily Bible Verse Hero -->
      <div class="card card-hero">
        <div class="card-body">
          <div style="display:flex;justify-content:space-between;align-items:center;gap:8px;">
            <span class="badge badge-gold">📖 ${t(state, "Today's Bible Verse", "இன்றைய வேத வசனம்")}</span>
            <span style="font-size:12px;color:rgba(255,255,255,0.8);font-weight:700;">${esc(verse.bookReference)}</span>
          </div>
          <p class="verse-quote">“${esc(isTamil(state) && verse.textTamil ? verse.textTamil : verse.textEnglish)}”</p>
          ${!isTamil(state) && verse.textTamil ? `<p class="verse-tamil">${esc(verse.textTamil)}</p>` : ""}
          ${(isTamil(state) ? verse.devotionalTamil : verse.devotionalEnglish) ? `
            <p style="margin:8px 0 0;font-size:13px;color:rgba(255,255,255,0.85);">
              ${esc(isTamil(state) ? verse.devotionalTamil : verse.devotionalEnglish)}
            </p>
          ` : ""}
          <div style="margin-top:12px;display:flex;justify-content:flex-end;">
            <button id="btn-share-verse" class="btn btn-gold btn-sm" type="button">Share Verse</button>
          </div>
        </div>
      </div>

      <!-- Church Family Birthdays & Wishes -->
      ${upcomingCelebrations.length > 0 ? `
        <div class="card">
          <div class="card-header">
            <h3>🎂 ${t(state, "Birthdays & Anniversaries", "பிறந்தநாள் & திருமண நாள்")}</h3>
            <span class="badge badge-blue">Next 14 days</span>
          </div>
          <div class="card-body stack-sm">
            ${upcomingCelebrations.map((c) => {
              const wished = Array.isArray(c.wishedByUids) && c.wishedByUids.includes(uid);
              const isAnniv = c.type === "WEDDING_ANNIVERSARY";
              const whenLabel = c.daysAway === 0 ? "Today 🎉" : c.daysAway === 1 ? "Tomorrow" : `In ${c.daysAway} days`;
              return `
                <div class="believer-celeb-row">
                  <div class="member-cell" style="min-width:0;flex:1;">
                    ${renderAvatar(c.memberName, c.profilePhotoUrl)}
                    <div style="min-width:0;">
                      <div style="font-weight:700;color:var(--navy-950);overflow:hidden;text-overflow:ellipsis;">${esc(c.memberName)}</div>
                      <div class="muted" style="font-size:12px;">
                        ${isAnniv ? "💍 Anniversary" : "🎂 Birthday"} • ${esc(c.displayDate || c.monthDay)} • <strong>${whenLabel}</strong>
                      </div>
                      <div class="muted" style="font-size:11.5px;">💌 ${Number(c.wishCount || 0)} church wishes</div>
                    </div>
                  </div>
                  <button class="btn ${wished ? "btn-outline" : "btn-gold"} btn-sm"
                          data-send-wish="${esc(c.celebrationId)}"
                          ${wished ? "disabled" : ""} type="button">
                    ${wished ? "Wished ✓" : "Send Wish"}
                  </button>
                </div>
              `;
            }).join("")}
          </div>
        </div>
      ` : ""}

      <!-- Church Announcements -->
      <div class="stack-sm">
        <div style="display:flex;justify-content:space-between;align-items:center;">
          <h3 style="margin:0;color:var(--navy-950);font-size:16px;">📣 ${t(state, "Church Announcements", "சபை அறிவிப்புகள்")}</h3>
          <span class="muted" style="font-size:12px;">${recentAnnouncements.length} notices</span>
        </div>
        ${recentAnnouncements.length === 0 ? `
          <div class="card"><div class="card-body empty-state">No church announcements yet.</div></div>
        ` : recentAnnouncements.map((a) => {
          const title = isTamil(state) && a.titleTamil ? a.titleTamil : (a.titleEnglish || a.titleTamil || "Notice");
          const body = isTamil(state) && a.bodyTamil ? a.bodyTamil : (a.bodyEnglish || a.bodyTamil || "");
          return `
            <div class="card">
              <div class="card-body stack-sm">
                <div style="display:flex;justify-content:space-between;align-items:center;gap:8px;flex-wrap:wrap;">
                  <span class="badge ${a.isUrgent ? "badge-red" : "badge-blue"}">${esc(String(a.category || "GENERAL_NOTICE").replace(/_/g, " "))}</span>
                  <span class="muted" style="font-size:12px;">${esc(a.publishDate || "")}</span>
                </div>
                <div style="font-weight:800;font-size:16px;color:var(--navy-950);">${esc(title)}</div>
                ${body ? `<p style="margin:0;font-size:14px;line-height:1.55;color:var(--ink-700);white-space:pre-line;">${esc(body)}</p>` : ""}
                ${renderBelieverPosterHtml(a.imageUrl, title)}
                ${a.author ? `<div class="muted" style="font-size:12px;">Posted by ${esc(a.author)}</div>` : ""}
              </div>
            </div>
          `;
        }).join("")}
      </div>

      ${church.serviceTimings ? `
        <div class="card">
          <div class="card-body">
            <div style="font-weight:700;color:var(--navy-950);margin-bottom:4px;">⛪ ${esc(church.name || "GRACE AG")} Service Timings</div>
            <div class="muted" style="font-size:13.5px;">${esc(church.serviceTimings)}</div>
          </div>
        </div>
      ` : ""}
    </div>
  `;

  bindPosterZooms(container);

  container.querySelector("#btn-dismiss-ios-hint")?.addEventListener("click", () => {
    localStorage.setItem("grace_ag_ios_hint_dismissed", "1");
    container.querySelector("#ios-install-banner")?.remove();
  });

  container.querySelector("#btn-home-lang")?.addEventListener("click", () => actions.toggleLanguage());

  container.querySelectorAll("[data-bnav]").forEach((btn) => {
    btn.addEventListener("click", () => actions.navigate(btn.dataset.bnav));
  });

  container.querySelector("#btn-share-verse")?.addEventListener("click", async () => {
    const shareText = `📖 ${verse.bookReference}\n"${verse.textEnglish}"${verse.textTamil ? `\n\n${verse.textTamil}` : ""}\n— ${church.name || "GRACE AG"}`;
    try {
      if (navigator.share) {
        await navigator.share({ title: `Daily Bible Verse — ${verse.bookReference}`, text: shareText });
      } else {
        await navigator.clipboard.writeText(shareText);
        showToast("Daily verse copied to clipboard!", "success");
      }
    } catch { /* cancelled */ }
  });

  container.querySelectorAll("[data-send-wish]").forEach((btn) => {
    btn.addEventListener("click", async () => {
      const cel = (state.celebrations || []).find((c) => c.celebrationId === btn.dataset.sendWish);
      if (!cel) return;
      btn.disabled = true;
      await actions.sendBelieverCelebrationWish(cel);
    });
  });
}

export function renderBelieverGivingView(container, state, actions) {
  const church = state.churchConfig || {};
  const dues = summarizeBelieverDues(state);
  const subs = state.believerSubscriptions || [];
  const offerings = state.believerOfferings || [];

  const payableMonths = [];
  const seenKeys = new Set();
  for (const s of subs) {
    const k = resolveSubMonthKey(s);
    const st = effectiveSubStatus(s);
    if (k && (st === "PENDING" || st === "OVERDUE") && !seenKeys.has(k)) {
      seenKeys.add(k);
      payableMonths.push({
        monthKey: k,
        monthYear: s.monthYear || monthYearFromKey(k),
        amountDue: Number(s.amountDue || dues.configuredAmount),
        subscriptionId: s.subscriptionId
      });
    }
  }
  if (!dues.curSub && !seenKeys.has(dues.curKey)) {
    payableMonths.unshift({
      monthKey: dues.curKey,
      monthYear: dues.curLabel,
      amountDue: dues.configuredAmount,
      subscriptionId: ""
    });
  }

  container.innerHTML = `
    <div class="believer-page stack">
      <!-- Household Monthly Subscription Card -->
      <div class="card card-hero">
        <div class="card-body stack-sm">
          <div style="display:flex;justify-content:space-between;align-items:center;gap:8px;flex-wrap:wrap;">
            <span class="badge badge-gold">🏠 Household Monthly Subscription</span>
            ${statusBadge(dues.curEffective)}
          </div>
          <div style="font-size:26px;font-weight:800;color:var(--white);">
            ${dues.totalDue > 0 ? `${formatCurrency(dues.totalDue)} Due` : "Paid / Up to Date"}
          </div>
          <div style="font-size:13px;color:rgba(255,255,255,0.85);">
            Current cycle: <strong>${esc(dues.curLabel)}</strong> (${formatCurrency(dues.configuredAmount)}/month per family)
            ${dues.unpaidPast.length > 0 ? ` • ${dues.unpaidPast.length} overdue past month(s)` : ""}
          </div>
          <div class="row-gap" style="margin-top:6px;">
            ${payableMonths.length > 0 ? `
              <button id="btn-submit-sub-proof" class="btn btn-gold" style="flex:1;" type="button">
                Submit Monthly Dues Payment
              </button>
            ` : ""}
            <button id="btn-give-offering" class="btn btn-outline" style="flex:1;color:var(--white);border-color:rgba(255,255,255,0.35);" type="button">
              + Give Offering / Tithe
            </button>
          </div>
        </div>
      </div>

      <!-- Church UPI & Bank Details -->
      ${(church.upiId || church.bankAccountDetails) ? `
        <div class="card">
          <div class="card-header">
            <h3>🏦 Church Payment Details</h3>
          </div>
          <div class="card-body stack-sm">
            ${church.upiId ? `
              <div class="kv-row">
                <div>
                  <div class="muted" style="font-size:11.5px;">Church UPI ID</div>
                  <strong style="font-size:14.5px;color:var(--navy-950);">${esc(church.upiId)}</strong>
                </div>
                <button id="btn-copy-upi" class="btn btn-outline btn-sm" type="button">Copy UPI</button>
              </div>
            ` : ""}
            ${church.bankAccountDetails ? `
              <div>
                <div class="muted" style="font-size:11.5px;">Bank Transfer Details</div>
                <div style="font-size:13.5px;color:var(--ink-700);white-space:pre-line;margin-top:2px;">${esc(church.bankAccountDetails)}</div>
              </div>
            ` : ""}
            <div class="muted" style="font-size:12px;">
              Pay via GPay, PhonePe, Paytm, or Bank Transfer, then submit your UTR / reference below for Pastor verification.
            </div>
          </div>
        </div>
      ` : ""}

      <!-- Monthly Subscription History -->
      <div class="card">
        <div class="card-header">
          <h3>📅 Monthly Dues History (${subs.length})</h3>
        </div>
        <div class="card-body stack-sm">
          ${subs.length === 0 ? `<div class="empty-state">No monthly subscription records yet.</div>` : subs.map((s) => {
            const st = effectiveSubStatus(s);
            return `
              <div class="believer-list-item">
                <div style="display:flex;justify-content:space-between;align-items:center;gap:8px;">
                  <strong style="color:var(--navy-950);">${esc(s.monthYear || monthYearFromKey(resolveSubMonthKey(s)))}</strong>
                  ${statusBadge(st)}
                </div>
                <div style="display:flex;justify-content:space-between;font-size:13px;color:var(--ink-700);margin-top:4px;">
                  <span>Amount: <strong>${formatCurrency(s.amountDue)}</strong></span>
                  <span>${s.paidDate ? `Date: ${esc(s.paidDate)}` : (s.dueDate ? `Due: ${esc(s.dueDate)}` : "")}</span>
                </div>
                ${s.receiptNumber ? `<div class="muted" style="font-size:12px;margin-top:2px;">Receipt: ${esc(s.receiptNumber)}</div>` : ""}
                ${s.transactionReference ? `<div class="muted" style="font-size:12px;">Ref/UTR: ${esc(s.transactionReference)}</div>` : ""}
                ${s.rejectionReason ? `<div class="alert alert-error" style="margin:6px 0 0;padding:8px 10px;font-size:12px;">Note: ${esc(s.rejectionReason)}</div>` : ""}
              </div>
            `;
          }).join("")}
        </div>
      </div>

      <!-- Offerings History -->
      <div class="card">
        <div class="card-header">
          <h3>🙌 My Offerings &amp; Tithes (${offerings.length})</h3>
        </div>
        <div class="card-body stack-sm">
          ${offerings.length === 0 ? `<div class="empty-state">No voluntary offerings submitted yet.</div>` : offerings.map((o) => `
            <div class="believer-list-item">
              <div style="display:flex;justify-content:space-between;align-items:center;gap:8px;">
                <strong style="color:var(--navy-950);">${esc(String(o.category || "GENERAL_OFFERING").replace(/_/g, " "))}</strong>
                ${statusBadge(o.status)}
              </div>
              <div style="display:flex;justify-content:space-between;font-size:13.5px;margin-top:4px;">
                <strong>${formatCurrency(o.amount)}</strong>
                <span class="muted">${esc(o.date || "")}</span>
              </div>
              ${o.receiptNumber ? `<div class="muted" style="font-size:12px;">Receipt: ${esc(o.receiptNumber)}</div>` : ""}
              ${o.transactionReference ? `<div class="muted" style="font-size:12px;">Ref/UTR: ${esc(o.transactionReference)}</div>` : ""}
            </div>
          `).join("")}
        </div>
      </div>
    </div>
  `;

  container.querySelector("#btn-copy-upi")?.addEventListener("click", async () => {
    try {
      await navigator.clipboard.writeText(church.upiId || "");
      showToast("Church UPI ID copied!", "success");
    } catch {
      showToast("Copy failed. Please copy manually.", "error");
    }
  });

  container.querySelector("#btn-submit-sub-proof")?.addEventListener("click", () => {
    openModal(
      "Submit Monthly Dues Proof",
      `
        <form id="modal-sub-form" class="stack">
          <label class="field">
            <span>Select Month *</span>
            <select name="monthKey" required>
              ${payableMonths.map((m) => `
                <option value="${esc(m.monthKey)}">${esc(m.monthYear)} — ${formatCurrency(m.amountDue)}</option>
              `).join("")}
            </select>
          </label>
          <label class="field">
            <span>Payment Method *</span>
            <select name="paymentMethod" required>
              <option value="UPI_ONLINE">UPI / GPay / PhonePe</option>
              <option value="BANK_TRANSFER">Bank Transfer (IMPS/NEFT)</option>
              <option value="CASH_CHURCH_OFFICE">Cash at Church Office</option>
            </select>
          </label>
          <label class="field">
            <span>UPI UTR / Transaction Reference *</span>
            <input name="transactionReference" required placeholder="Enter 12-digit UTR or receipt reference" />
          </label>
          <button class="btn btn-primary btn-lg btn-full" type="submit">Submit for Pastor Verification</button>
        </form>
      `,
      (body) => {
        body.querySelector("#modal-sub-form")?.addEventListener("submit", async (e) => {
          e.preventDefault();
          const fd = new FormData(e.target);
          const chosenKey = String(fd.get("monthKey") || dues.curKey);
          const item = payableMonths.find((m) => m.monthKey === chosenKey) || payableMonths[0];
          const ok = await actions.submitBelieverSubscriptionPayment({
            existingSubscriptionId: item.subscriptionId,
            monthKey: item.monthKey,
            monthYear: item.monthYear,
            amountDue: item.amountDue,
            paymentMethod: String(fd.get("paymentMethod") || "UPI_ONLINE"),
            transactionReference: String(fd.get("transactionReference") || "")
          });
          if (ok) closeModal();
        });
      }
    );
  });

  container.querySelector("#btn-give-offering")?.addEventListener("click", () => {
    openModal(
      "Submit Offering / Tithe",
      `
        <form id="modal-offering-form" class="stack">
          <label class="field">
            <span>Offering Category *</span>
            <select name="category" required>
              <option value="TITHE">Tithe (தசமபாகம்)</option>
              <option value="GENERAL_OFFERING">General Offering</option>
              <option value="MISSIONARY_SUPPORT">Missionary Support</option>
              <option value="BUILDING_FUND">Building Fund</option>
              <option value="CHARITY_WELFARE">Charity &amp; Welfare</option>
              <option value="SPECIAL_THANKSGIVING">Special Thanksgiving</option>
            </select>
          </label>
          <label class="field">
            <span>Amount (₹) *</span>
            <input name="amount" type="number" min="1" max="10000000" step="1" required placeholder="Enter amount" />
          </label>
          <label class="field">
            <span>Payment Method *</span>
            <select name="paymentMethod" required>
              <option value="UPI_ONLINE">UPI / GPay / PhonePe</option>
              <option value="BANK_TRANSFER">Bank Transfer</option>
              <option value="CASH_CHURCH_OFFICE">Cash at Church Office</option>
            </select>
          </label>
          <label class="field">
            <span>UPI UTR / Reference Number *</span>
            <input name="transactionReference" required placeholder="Enter UTR or reference number" />
          </label>
          <label class="field">
            <span>Prayer / Thanksgiving Note (optional)</span>
            <input name="note" placeholder="Optional dedication note" />
          </label>
          <button class="btn btn-primary btn-lg btn-full" type="submit">Submit Offering</button>
        </form>
      `,
      (body) => {
        body.querySelector("#modal-offering-form")?.addEventListener("submit", async (e) => {
          e.preventDefault();
          const fd = new FormData(e.target);
          const ok = await actions.submitBelieverOffering({
            category: String(fd.get("category") || "GENERAL_OFFERING"),
            amount: Number(fd.get("amount") || 0),
            paymentMethod: String(fd.get("paymentMethod") || "UPI_ONLINE"),
            transactionReference: String(fd.get("transactionReference") || ""),
            note: String(fd.get("note") || "")
          });
          if (ok) closeModal();
        });
      }
    );
  });
}

export function renderBelieverEventsView(container, state, actions) {
  const uid = state.currentUserProfile?.uid || "";
  const events = state.events || [];
  const sermons = state.sermons || [];
  const groups = state.fellowshipGroups || [];
  const subTab = state.ui?.believerEventsTab || "events";

  container.innerHTML = `
    <div class="believer-page stack">
      <div class="tabs" style="width:100%;display:grid;grid-template-columns:repeat(3,1fr);">
        <button class="tab-btn ${subTab === "events" ? "active" : ""}" data-etab="events" type="button">Events (${events.length})</button>
        <button class="tab-btn ${subTab === "sermons" ? "active" : ""}" data-etab="sermons" type="button">Sermons (${sermons.length})</button>
        <button class="tab-btn ${subTab === "groups" ? "active" : ""}" data-etab="groups" type="button">Fellowship (${groups.length})</button>
      </div>

      ${subTab === "events" ? `
        <div class="stack-sm">
          ${events.length === 0 ? `<div class="card"><div class="card-body empty-state">No upcoming church events scheduled.</div></div>` : events.map((ev) => {
            const attendees = Array.isArray(ev.attendeeIds) ? ev.attendeeIds : [];
            const isGoing = attendees.includes(uid);
            const title = isTamil(state) && ev.titleTamil ? ev.titleTamil : (ev.titleEnglish || "Church Event");
            const desc = isTamil(state) && ev.descriptionTamil ? ev.descriptionTamil : (ev.descriptionEnglish || "");
            const capacity = Number(ev.capacity || 200);
            const registered = Number(ev.registeredCount ?? attendees.length);
            return `
              <div class="card">
                <div class="card-body stack-sm">
                  <div style="display:flex;justify-content:space-between;align-items:center;gap:8px;flex-wrap:wrap;">
                    <span class="badge badge-blue">${esc(String(ev.category || "OTHER_EVENT").replace(/_/g, " "))}</span>
                    <span class="badge ${isGoing ? "badge-green" : "badge-gray"}">${registered} / ${capacity} Going</span>
                  </div>
                  <div style="font-size:16.5px;font-weight:800;color:var(--navy-950);">${esc(title)}</div>
                  <div class="muted" style="font-size:13px;">
                    📅 ${esc(ev.eventDate || "")} ${ev.startTime ? `• ⏰ ${esc(ev.startTime)}` : ""}
                    ${ev.venue ? `<br/>📍 ${esc(ev.venue)}` : ""}
                  </div>
                  ${desc ? `<p style="margin:0;font-size:13.5px;color:var(--ink-700);">${esc(desc)}</p>` : ""}
                  ${renderBelieverPosterHtml(ev.imageUrl, title)}
                  <button class="btn ${isGoing ? "btn-outline" : "btn-primary"} btn-full"
                          data-rsvp-event="${esc(ev.eventId)}" type="button">
                    ${isGoing ? "✓ You're Going (Tap to Cancel)" : "RSVP — I'm Attending"}
                  </button>
                </div>
              </div>
            `;
          }).join("")}
        </div>
      ` : subTab === "sermons" ? `
        <div class="stack-sm">
          ${sermons.length === 0 ? `<div class="card"><div class="card-body empty-state">No sermons uploaded yet.</div></div>` : sermons.map((s) => `
            <div class="card">
              <div class="card-body stack-sm">
                <div style="font-weight:800;font-size:16px;color:var(--navy-950);">${esc(isTamil(state) && s.titleTamil ? s.titleTamil : s.titleEnglish)}</div>
                <div class="muted" style="font-size:13px;">🎙️ ${esc(s.speakerName || "")} ${s.scriptureReference ? `• 📖 ${esc(s.scriptureReference)}` : ""}</div>
                ${s.notesSummary ? `<p style="margin:0;font-size:13.5px;color:var(--ink-700);">${esc(s.notesSummary)}</p>` : ""}
                ${s.videoUrl && String(s.videoUrl).startsWith("https://") ? `
                  <a class="btn btn-primary btn-sm" href="${esc(s.videoUrl)}" target="_blank" rel="noopener noreferrer">▶ Watch Sermon</a>
                ` : ""}
              </div>
            </div>
          `).join("")}
        </div>
      ` : `
        <div class="stack-sm">
          ${groups.length === 0 ? `<div class="card"><div class="card-body empty-state">No fellowship groups listed yet.</div></div>` : groups.map((g) => `
            <div class="card">
              <div class="card-body stack-sm">
                <div style="display:flex;justify-content:space-between;align-items:center;gap:8px;">
                  <strong style="color:var(--navy-950);font-size:15.5px;">${esc(isTamil(state) && g.nameTamil ? g.nameTamil : g.nameEnglish)}</strong>
                  <span class="badge badge-blue">${Number(g.memberCount || 0)} members</span>
                </div>
                <div class="muted" style="font-size:13px;">
                  👤 Leader: ${esc(g.leaderName || "—")} ${g.leaderPhone ? `(${esc(g.leaderPhone)})` : ""}
                  ${g.meetingSchedule ? `<br/>⏰ ${esc(g.meetingSchedule)}` : ""}
                  ${g.meetingLocation ? `<br/>📍 ${esc(g.meetingLocation)}` : ""}
                </div>
              </div>
            </div>
          `).join("")}
        </div>
      `}
    </div>
  `;

  bindPosterZooms(container);
  container.querySelectorAll("[data-etab]").forEach((btn) => {
    btn.addEventListener("click", () => {
      state.ui.believerEventsTab = btn.dataset.etab;
      actions.rerender();
    });
  });
  container.querySelectorAll("[data-rsvp-event]").forEach((btn) => {
    btn.addEventListener("click", async () => {
      const ev = events.find((e) => e.eventId === btn.dataset.rsvpEvent);
      if (!ev) return;
      btn.disabled = true;
      await actions.toggleBelieverEventRsvp(ev);
    });
  });
}

export function renderBelieverPrayerView(container, state, actions) {
  const prayers = state.believerPrayers || [];

  container.innerHTML = `
    <div class="believer-page stack">
      <div class="card">
        <div class="card-header">
          <h3>🙏 ${t(state, "Submit Prayer Request", "ஜெப விண்ணப்பம்")}</h3>
          <button id="btn-request-visit" class="btn btn-outline btn-sm" type="button">🏥 Request Visit</button>
        </div>
        <div class="card-body">
          <form id="believer-prayer-form" class="stack-sm">
            <label class="field">
              <span>Prayer Title *</span>
              <input name="title" required maxlength="180" placeholder="Short topic for prayer" />
            </label>
            <label class="field">
              <span>Prayer Details *</span>
              <textarea name="description" required maxlength="1800" placeholder="Share how our Pastors can pray with you..."></textarea>
            </label>
            <label class="field">
              <span>Privacy Level</span>
              <select name="privacy">
                <option value="PASTOR_ONLY">Confidential — Pastor Only</option>
                <option value="PRAYER_INTERCESSORS">Prayer Intercessors Team</option>
                <option value="CHURCH_FAMILY">Church Family</option>
              </select>
            </label>
            <label class="checkbox-row">
              <input name="isAnonymous" type="checkbox" />
              <span>Keep my name anonymous</span>
            </label>
            <button class="btn btn-primary btn-lg btn-full" type="submit">Send Prayer Request</button>
          </form>
        </div>
      </div>

      <div class="card">
        <div class="card-header">
          <h3>My Prayer Requests (${prayers.length})</h3>
        </div>
        <div class="card-body stack-sm">
          ${prayers.length === 0 ? `<div class="empty-state">You haven't submitted any prayer requests yet.</div>` : prayers.map((p) => `
            <div class="believer-list-item">
              <div style="display:flex;justify-content:space-between;align-items:center;gap:8px;">
                <strong style="color:var(--navy-950);">${esc(p.title)}</strong>
                ${statusBadge(p.status)}
              </div>
              <p style="margin:6px 0 0;font-size:13.5px;color:var(--ink-700);">${esc(p.description)}</p>
              <div class="muted" style="font-size:12px;margin-top:4px;">
                🔒 ${esc(String(p.privacy || "PASTOR_ONLY").replace(/_/g, " "))} ${p.submittedDate ? `• ${esc(p.submittedDate)}` : ""}
              </div>
              ${p.pastorResponse ? `
                <div class="alert alert-info" style="margin:8px 0 0;padding:10px 12px;">
                  <strong>Pastor's Note:</strong> ${esc(p.pastorResponse)}
                </div>
              ` : ""}
            </div>
          `).join("")}
        </div>
      </div>
    </div>
  `;

  container.querySelector("#believer-prayer-form")?.addEventListener("submit", async (e) => {
    e.preventDefault();
    const btn = e.target.querySelector("button[type='submit']");
    if (btn) btn.disabled = true;
    const fd = new FormData(e.target);
    const ok = await actions.submitBelieverPrayer({
      title: String(fd.get("title") || ""),
      description: String(fd.get("description") || ""),
      privacy: String(fd.get("privacy") || "PASTOR_ONLY"),
      isAnonymous: fd.get("isAnonymous") === "on"
    });
    if (ok) e.target.reset();
    if (btn) btn.disabled = false;
  });

  container.querySelector("#btn-request-visit")?.addEventListener("click", () => {
    openModal(
      "Request Pastoral Visit",
      `
        <form id="modal-visit-form" class="stack">
          <label class="field">
            <span>Care Type *</span>
            <select name="careType" required>
              <option value="HOSPITAL_VISIT">Hospital Visit</option>
              <option value="HOME_BLESSING">Home Blessing / Prayer</option>
              <option value="BEREAVEMENT_CARE">Bereavement / Comfort</option>
            </select>
          </label>
          <label class="field">
            <span>Location / Hospital Room</span>
            <input name="locationDetails" placeholder="Hospital name, room, or home address" />
          </label>
          <label class="field">
            <span>Notes for Pastor *</span>
            <textarea name="notes" required placeholder="Share details or preferred visit timing"></textarea>
          </label>
          <button class="btn btn-primary btn-lg btn-full" type="submit">Send Visit Request</button>
        </form>
      `,
      (body) => {
        body.querySelector("#modal-visit-form")?.addEventListener("submit", async (e) => {
          e.preventDefault();
          const fd = new FormData(e.target);
          const ok = await actions.requestPastoralVisit({
            careType: String(fd.get("careType") || "HOME_BLESSING"),
            locationDetails: String(fd.get("locationDetails") || ""),
            notes: String(fd.get("notes") || "")
          });
          if (ok) closeModal();
        });
      }
    );
  });
}

export function renderBelieverProfileView(container, state, actions) {
  const profile = state.currentUserProfile || {};
  const member = state.believerMember || {};
  const family = state.believerFamily || null;
  const church = state.churchConfig || {};
  const displayName = member.fullName || profile.displayName || "Believer";
  const membershipId = member.membershipId || profile.membershipId || "Pending ID";
  const resolvedPhone = member.phoneNumber || profile.phoneNumber || "";
  const resolvedEmail = member.email || profile.email || "";
  const photo = resolvePhotoUrl(member.profilePhotoUrl, profile.photoUrl);
  const dependents = Array.isArray(family?.dependentMembers) ? family.dependentMembers : [];

  const maritalStatus = String(member.maritalStatus || "SINGLE").toUpperCase();
  const maritalLabel = maritalStatus === "MARRIED" ? "Married" : maritalStatus === "WIDOWED" ? "Widowed" : "Single";
  const savedChildren = Array.isArray(member.children) ? member.children : [];
  const savedChildrenCount = Math.min(10, Math.max(Number(member.childrenCount || 0), savedChildren.length));
  const savedBaptismStatus = String(member.baptismStatus || "NOT_BAPTIZED");
  const savedGroups = Array.isArray(member.volunteeredGroups) && member.volunteeredGroups.length > 0
    ? member.volunteeredGroups
    : VOLUNTEER_GROUPS.filter((grp) => String(member.ministryGroup || "").toLowerCase().includes(grp.toLowerCase()));
  const formattedAddress = [member.address, member.pincode ? `PIN: ${member.pincode}` : ""].filter(Boolean).join(", ");

  const hasIncompleteProfile = !member.occupation || !member.pincode || !member.address || !member.dateOfBirth || !member.gender || !member.acceptedChurchDoctrine || !member.committedToTitheOffering;

  const infoRow = (label, value) => `
    <div style="display:flex;justify-content:space-between;gap:12px;padding:6px 0;border-bottom:1px solid #eef2f7;font-size:13px;">
      <span class="muted" style="flex:0 0 42%;">${esc(label)}</span>
      <span style="flex:1;text-align:right;font-weight:${value ? "600" : "400"};color:${value ? "var(--navy-950)" : "var(--muted)"};">
        ${esc(value || "Not added yet")}
      </span>
    </div>
  `;

  const commitRow = (label, checked) => `
    <div style="display:flex;align-items:center;justify-content:space-between;gap:8px;padding:8px 10px;border-radius:10px;border:1px solid ${checked ? "#86efac" : "var(--border)"};background:${checked ? "#f0fdf4" : "#f8fafc"};font-size:13px;">
      <span style="font-weight:${checked ? "600" : "400"};color:var(--navy-950);">${checked ? "✅" : "⬜"} ${esc(label)}</span>
      <span class="badge ${checked ? "badge-green" : "badge-gray"}">${checked ? "Accepted" : "Pending"}</span>
    </div>
  `;

  container.innerHTML = `
    <div class="believer-page stack">
      <!-- Digital Membership ID Card -->
      <div class="id-card-box">
        <div style="display:flex;justify-content:space-between;align-items:center;">
          <span style="font-size:11px;font-weight:800;letter-spacing:0.12em;color:var(--gold-500);text-transform:uppercase;">
            ${esc(church.name || "GRACE AG")} • DIGITAL MEMBER ID
          </span>
          <span class="badge badge-green">ACTIVE</span>
        </div>
        <div class="member-cell" style="margin:16px 0;">
          ${renderAvatar(displayName, photo)}
          <div>
            <div style="font-size:19px;font-weight:800;color:var(--white);">${esc(displayName)}</div>
            <div style="font-size:13px;color:var(--gold-500);font-weight:700;letter-spacing:0.05em;">${esc(membershipId)}</div>
            ${member.occupation ? `<div style="font-size:12px;color:rgba(255,255,255,0.82);margin-top:2px;">${esc(member.occupation)}</div>` : ""}
          </div>
        </div>
        <div class="id-card-meta">
          <div>
            <div style="font-size:10.5px;opacity:0.7;">PHONE</div>
            <div style="font-weight:700;">${esc(resolvedPhone || "—")}</div>
          </div>
          <div>
            <div style="font-size:10.5px;opacity:0.7;">HOUSEHOLD</div>
            <div style="font-weight:700;">${esc(family?.familyName || member.familyName || "Individual")}</div>
          </div>
          <div>
            <div style="font-size:10.5px;opacity:0.7;">BAPTISM</div>
            <div style="font-weight:700;">${esc(savedBaptismStatus.replace(/_/g, " "))}</div>
          </div>
        </div>
      </div>

      <!-- Complete Registration Record Summary -->
      <div class="card">
        <div class="card-header" style="display:flex;justify-content:space-between;align-items:center;gap:8px;flex-wrap:wrap;">
          <h3>📋 Complete Member Profile Record</h3>
          <button id="btn-jump-edit-profile" class="btn btn-primary btn-sm" type="button">
            ${hasIncompleteProfile ? "Complete / Update Profile" : "Edit Profile"}
          </button>
        </div>
        <div class="card-body stack-sm">
          ${hasIncompleteProfile ? `
            <div style="padding:10px 12px;border-radius:10px;background:#fffbeb;border:1px solid #fcd34d;color:#78350f;font-size:13px;">
              <strong>Profile Incomplete:</strong> Some registration details are not filled in yet. Use the form below to update your photo, address, pincode, marital &amp; children details, parents, baptism, volunteer groups &amp; church commitments.
            </div>
          ` : ""}

          <div style="font-weight:800;color:var(--navy-950);font-size:13.5px;margin-top:4px;">1. Personal &amp; Residential Information</div>
          <div>
            ${infoRow("Full Name", displayName)}
            ${infoRow("Mobile Number", resolvedPhone)}
            ${infoRow("Email Address", resolvedEmail)}
            ${infoRow("Date of Birth", member.dateOfBirth)}
            ${infoRow("Gender", member.gender)}
            ${infoRow("Occupation", member.occupation)}
            ${infoRow("Residential Address", formattedAddress)}
            ${infoRow("Pincode", member.pincode)}
          </div>

          <div style="font-weight:800;color:var(--navy-950);font-size:13.5px;margin-top:8px;">2. Marital Status, Children &amp; Parents</div>
          <div>
            ${infoRow("Marital Status", maritalLabel)}
            ${(maritalStatus === "MARRIED" || member.spouseName) ? infoRow("Spouse Name", member.spouseName) : ""}
            ${(maritalStatus === "MARRIED" || member.weddingAnniversary) ? infoRow("Wedding Anniversary", member.weddingAnniversary) : ""}
            ${(maritalStatus !== "SINGLE" || savedChildrenCount > 0) ? infoRow("Children Count", String(savedChildrenCount)) : ""}
            ${savedChildren.length > 0 ? `
              <div style="margin:8px 0;display:flex;flex-direction:column;gap:6px;">
                ${savedChildren.map((ch, idx) => `
                  <div style="padding:8px 10px;border-radius:10px;background:#f8fbff;border:1px solid var(--border);font-size:13px;">
                    <strong>Child ${idx + 1}: ${esc(ch.name || "Unnamed")}</strong>
                    <div class="muted" style="font-size:12px;">${esc([ch.gender, ch.dateOfBirth ? `DOB: ${ch.dateOfBirth}` : ""].filter(Boolean).join(" • ") || "Details pending")}</div>
                  </div>
                `).join("")}
              </div>
            ` : ""}
            ${infoRow("Father's Name", member.fatherName)}
            ${infoRow("Mother's Name", member.motherName)}
            ${infoRow("Parents' Contact", member.parentsPhone)}
          </div>

          <div style="font-weight:800;color:var(--navy-950);font-size:13.5px;margin-top:8px;">3. Baptism &amp; Spiritual Record</div>
          <div>
            ${infoRow("Water Baptism Status", savedBaptismStatus.replace(/_/g, " "))}
            ${member.baptismDate ? infoRow("Water Baptism Date", member.baptismDate) : ""}
            ${member.baptismPlace ? infoRow("Baptism Church / Place", member.baptismPlace) : ""}
            ${member.baptizedBy ? infoRow("Baptized By Pastor", member.baptizedBy) : ""}
            ${infoRow("Holy Spirit Baptism", member.holySpiritBaptized ? "Yes — Received" : "Not specified")}
          </div>

          <div style="font-weight:800;color:var(--navy-950);font-size:13.5px;margin-top:8px;">4. Fellowship &amp; Volunteer Groups</div>
          ${savedGroups.length > 0 ? `
            <div style="display:flex;flex-wrap:wrap;gap:6px;">
              ${savedGroups.map((g) => `<span class="badge badge-blue">${esc(g)}</span>`).join("")}
            </div>
          ` : `<div class="muted" style="font-size:13px;">No volunteer groups selected yet</div>`}
          ${member.ministryGroup ? infoRow("Care Cell / Ministry Note", member.ministryGroup) : ""}

          <div style="font-weight:800;color:var(--navy-950);font-size:13.5px;margin-top:8px;">5. Church Doctrine &amp; Stewardship Commitments</div>
          <div class="stack-sm">
            ${commitRow("Church Doctrine & Statement of Faith", Boolean(member.acceptedChurchDoctrine))}
            ${commitRow("Worship Fellowship & Church Discipline", Boolean(member.acceptedChurchDiscipline))}
            ${commitRow("Tithe & Freewill Offering Commitment", Boolean(member.committedToTitheOffering))}
            ${commitRow("Monthly Family Subscription Support", Boolean(member.committedToMonthlyDues))}
          </div>
        </div>
      </div>

      <!-- Full Editable Profile Form (Works for Both Previous & New Users) -->
      <div id="edit-full-profile-card" class="card">
        <div class="card-header">
          <h3>✏️ Update Full Profile &amp; Registration Details</h3>
        </div>
        <div class="card-body">
          <form id="believer-profile-form" class="stack-sm">
            <div style="display:flex;align-items:center;gap:12px;padding:10px;border:1px solid var(--border);border-radius:12px;background:#f8fbff;">
              <div id="prof-photo-preview">${renderAvatar(displayName, photo)}</div>
              <label class="field" style="flex:1;margin:0;">
                <span>Update Profile Photo</span>
                <input id="believer-photo-file" type="file" accept="image/*" />
              </label>
            </div>

            <div style="font-weight:800;color:var(--navy-950);font-size:14px;border-bottom:1px solid var(--border);padding-bottom:6px;margin-top:4px;">
              1. Personal &amp; Residential Information
            </div>
            <label class="field">
              <span>Full Name *</span>
              <input name="fullName" required value="${esc(displayName)}" />
            </label>
            <div class="grid-2">
              <label class="field">
                <span>Mobile Number *</span>
                <input name="phoneNumber" type="tel" required value="${esc(resolvedPhone)}" />
              </label>
              <label class="field">
                <span>Email Address</span>
                <input name="email" type="email" value="${esc(resolvedEmail)}" />
              </label>
            </div>
            <div class="grid-2">
              <label class="field">
                <span>Gender</span>
                <select name="gender">
                  <option value="" ${!member.gender ? "selected" : ""}>Select Gender</option>
                  <option value="Male" ${String(member.gender || "").toLowerCase() === "male" ? "selected" : ""}>Male</option>
                  <option value="Female" ${String(member.gender || "").toLowerCase() === "female" ? "selected" : ""}>Female</option>
                </select>
              </label>
              <label class="field">
                <span>Date of Birth (DD/MM/YYYY)</span>
                <input name="dateOfBirth" value="${esc(member.dateOfBirth || "")}" placeholder="DD/MM/YYYY" />
              </label>
            </div>
            <label class="field">
              <span>Occupation / Profession</span>
              <input name="occupation" value="${esc(member.occupation || "")}" placeholder="Enter your occupation or field of work" />
            </label>
            <label class="field">
              <span>Full Residential Address</span>
              <textarea name="address" rows="2" placeholder="Door no., street, locality, city, state">${esc(member.address || "")}</textarea>
            </label>
            <label class="field">
              <span>Pincode (6 Digits)</span>
              <input name="pincode" inputmode="numeric" maxlength="6" value="${esc(member.pincode || "")}" placeholder="6-digit postal pincode" />
            </label>

            <div style="font-weight:800;color:var(--navy-950);font-size:14px;border-bottom:1px solid var(--border);padding-bottom:6px;margin-top:8px;">
              2. Marital Status &amp; Children
            </div>
            <label class="field">
              <span>Marital Status</span>
              <select id="prof-marital-status" name="maritalStatus">
                <option value="SINGLE" ${maritalStatus === "SINGLE" ? "selected" : ""}>Single (Not Married)</option>
                <option value="MARRIED" ${maritalStatus === "MARRIED" ? "selected" : ""}>Married (Yes)</option>
                <option value="WIDOWED" ${maritalStatus === "WIDOWED" ? "selected" : ""}>Widowed</option>
              </select>
            </label>
            <div id="prof-spouse-section" class="stack-sm" style="display:${maritalStatus === "MARRIED" ? "flex" : "none"};">
              <div class="grid-2">
                <label class="field">
                  <span>Spouse Full Name *</span>
                  <input id="prof-spouse-name" name="spouseName" value="${esc(member.spouseName || "")}" placeholder="Enter spouse's full name" ${maritalStatus === "MARRIED" ? "required" : ""} />
                </label>
                <label class="field">
                  <span>Wedding Anniversary (Optional)</span>
                  <input name="weddingAnniversary" value="${esc(member.weddingAnniversary || "")}" placeholder="DD/MM/YYYY" />
                </label>
              </div>
            </div>
            <div id="prof-children-wrapper" class="stack-sm" style="display:${maritalStatus === "MARRIED" || maritalStatus === "WIDOWED" ? "flex" : "none"};">
              <label class="field">
                <span>How many children do you have?</span>
                <select id="prof-children-count" name="childrenCount">
                  ${[0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10].map((n) => `<option value="${n}" ${savedChildrenCount === n ? "selected" : ""}>${n}</option>`).join("")}
                </select>
              </label>
              <div id="prof-children-rows" class="stack-sm"></div>
            </div>

            <div style="font-weight:800;color:var(--navy-950);font-size:14px;border-bottom:1px solid var(--border);padding-bottom:6px;margin-top:8px;">
              3. Parents' Details
            </div>
            <div class="grid-2">
              <label class="field">
                <span>Father's Full Name</span>
                <input name="fatherName" value="${esc(member.fatherName || "")}" placeholder="Father's full name" />
              </label>
              <label class="field">
                <span>Mother's Full Name</span>
                <input name="motherName" value="${esc(member.motherName || "")}" placeholder="Mother's full name" />
              </label>
            </div>
            <label class="field">
              <span>Parents' Contact Number (Optional)</span>
              <input name="parentsPhone" type="tel" value="${esc(member.parentsPhone || "")}" placeholder="Parents' mobile number" />
            </label>

            <div style="font-weight:800;color:var(--navy-950);font-size:14px;border-bottom:1px solid var(--border);padding-bottom:6px;margin-top:8px;">
              4. Baptism Details
            </div>
            <label class="field">
              <span>Water Baptism Status</span>
              <select id="prof-baptism-status" name="baptismStatus">
                <option value="BAPTIZED" ${savedBaptismStatus === "BAPTIZED" ? "selected" : ""}>Water Baptized</option>
                <option value="NOT_BAPTIZED" ${savedBaptismStatus === "NOT_BAPTIZED" ? "selected" : ""}>Not Yet Baptized</option>
                <option value="PENDING" ${savedBaptismStatus === "PENDING" ? "selected" : ""}>Requested Baptism</option>
              </select>
            </label>
            <div id="prof-baptism-details" class="stack-sm" style="display:${savedBaptismStatus === "BAPTIZED" ? "flex" : "none"};">
              <div class="grid-2">
                <label class="field">
                  <span>Water Baptism Date</span>
                  <input name="baptismDate" value="${esc(member.baptismDate || "")}" placeholder="DD/MM/YYYY" />
                </label>
                <label class="field">
                  <span>Baptized By Pastor</span>
                  <input name="baptizedBy" value="${esc(member.baptizedBy || "")}" placeholder="Pastor's name" />
                </label>
              </div>
              <label class="field">
                <span>Baptism Church / Place</span>
                <input name="baptismPlace" value="${esc(member.baptismPlace || "")}" placeholder="Church or location" />
              </label>
            </div>
            <label class="checkbox-row">
              <input name="holySpiritBaptized" type="checkbox" ${member.holySpiritBaptized ? "checked" : ""} />
              <span>Baptized in the Holy Spirit</span>
            </label>

            <div style="font-weight:800;color:var(--navy-950);font-size:14px;border-bottom:1px solid var(--border);padding-bottom:6px;margin-top:8px;">
              5. Fellowship &amp; Volunteer Groups
            </div>
            <div style="display:grid;grid-template-columns:repeat(auto-fill,minmax(160px,1fr));gap:8px;">
              ${VOLUNTEER_GROUPS.map((grp) => `
                <label class="checkbox-row" style="padding:8px 10px;border:1px solid var(--border);border-radius:10px;background:#fff;">
                  <input name="volunteeredGroups" type="checkbox" value="${esc(grp)}" ${savedGroups.includes(grp) ? "checked" : ""} />
                  <span style="font-size:13px;">${esc(grp)}</span>
                </label>
              `).join("")}
            </div>
            <label class="field">
              <span>Other Fellowship / Care Cell Area (Optional)</span>
              <input name="ministryGroup" value="${esc(member.ministryGroup || "")}" placeholder="Enter area care cell or ministry note" />
            </label>

            <div style="font-weight:800;color:var(--navy-950);font-size:14px;border-bottom:1px solid var(--border);padding-bottom:6px;margin-top:8px;">
              6. Church Doctrine &amp; Stewardship Commitments
            </div>
            <label class="checkbox-row" style="padding:10px;border:1px solid var(--border);border-radius:10px;background:#f8fbff;align-items:flex-start;">
              <input name="acceptedChurchDoctrine" type="checkbox" ${member.acceptedChurchDoctrine ? "checked" : ""} />
              <span style="font-size:13px;"><strong>Church Doctrine Acceptance</strong> — I accept the GRACE AG / Assemblies of God Church Doctrine and Statement of Fundamental Truths.</span>
            </label>
            <label class="checkbox-row" style="padding:10px;border:1px solid var(--border);border-radius:10px;background:#f8fbff;align-items:flex-start;">
              <input name="acceptedChurchDiscipline" type="checkbox" ${member.acceptedChurchDiscipline ? "checked" : ""} />
              <span style="font-size:13px;"><strong>Worship Fellowship &amp; Discipline</strong> — I commit to regular worship fellowship and pastoral accountability.</span>
            </label>
            <label class="checkbox-row" style="padding:10px;border:1px solid var(--border);border-radius:10px;background:#f8fbff;align-items:flex-start;">
              <input name="committedToTitheOffering" type="checkbox" ${member.committedToTitheOffering ? "checked" : ""} />
              <span style="font-size:13px;"><strong>Tithe &amp; Offering Commitment</strong> — I commit to faithfully honoring the Lord through Tithes (10%) and Freewill Offerings.</span>
            </label>
            <label class="checkbox-row" style="padding:10px;border:1px solid var(--border);border-radius:10px;background:#f8fbff;align-items:flex-start;">
              <input name="committedToMonthlyDues" type="checkbox" ${member.committedToMonthlyDues ? "checked" : ""} />
              <span style="font-size:13px;"><strong>Monthly Family Subscription Support</strong> — I agree to support the church through Monthly Family Subscription dues.</span>
            </label>

            <button class="btn btn-primary btn-lg btn-full" type="submit" style="margin-top:8px;">Save All Profile Changes</button>
          </form>
        </div>
      </div>

      <!-- My Church Family -->
      <div class="card">
        <div class="card-header">
          <h3>🏠 My Church Family (${1 + dependents.length})</h3>
          <button id="btn-add-dependent" class="btn btn-outline btn-sm" type="button">+ Add Member</button>
        </div>
        <div class="card-body stack-sm">
          <div class="believer-list-item">
            <div style="display:flex;justify-content:space-between;align-items:center;">
              <strong>${esc(family?.headName || displayName)}</strong>
              <span class="badge badge-gold">Household Head</span>
            </div>
          </div>
          ${dependents.map((d) => `
            <div class="believer-list-item" style="display:flex;justify-content:space-between;align-items:center;gap:8px;">
              <div>
                <strong>${esc(d.name)}</strong>
                <div class="muted" style="font-size:12px;">${esc(d.relationship || "Family Member")} ${d.membershipId ? `• ${esc(d.membershipId)}` : ""}</div>
              </div>
              <span class="badge ${d.linkedUid ? "badge-green" : "badge-gray"}">${d.linkedUid ? "Linked Account" : "Dependent"}</span>
            </div>
          `).join("")}
        </div>
      </div>

      <!-- Church Office & Account Actions -->
      <div class="card">
        <div class="card-body stack-sm">
          <div style="font-weight:700;color:var(--navy-950);">⛪ ${esc(church.name || "GRACE AG")} Office</div>
          ${church.address ? `<div class="muted" style="font-size:13px;">📍 ${esc(church.address)}</div>` : ""}
          ${church.phone ? `<div class="muted" style="font-size:13px;">📞 ${esc(church.phone)}</div>` : ""}
          ${church.email ? `<div class="muted" style="font-size:13px;">✉️ ${esc(church.email)}</div>` : ""}
          <div class="row-gap" style="margin-top:8px;">
            <button id="btn-profile-lang" class="btn btn-outline" style="flex:1;" type="button">
              Language: ${isTamil(state) ? "தமிழ்" : "English"}
            </button>
            <button id="btn-profile-signout" class="btn btn-danger" style="flex:1;" type="button">Sign Out</button>
          </div>
        </div>
      </div>
    </div>
  `;

  container.querySelector("#btn-jump-edit-profile")?.addEventListener("click", () => {
    container.querySelector("#edit-full-profile-card")?.scrollIntoView({ behavior: "smooth", block: "start" });
  });
  container.querySelector("#btn-profile-lang")?.addEventListener("click", () => actions.toggleLanguage());
  container.querySelector("#btn-profile-signout")?.addEventListener("click", () => actions.signOutNow());

  let pendingPhotoDataUri = null;
  const profPhotoPreview = container.querySelector("#prof-photo-preview");
  container.querySelector("#believer-photo-file")?.addEventListener("change", async (e) => {
    const file = e.target.files?.[0];
    if (!file) return;
    try {
      showToast("Compressing photo...", "info");
      pendingPhotoDataUri = await compressImageFileToDataUri(file, 512, 180000);
      if (profPhotoPreview) {
        profPhotoPreview.innerHTML = renderAvatar(displayName, pendingPhotoDataUri);
      }
      showToast("Photo ready! Tap Save All Profile Changes.", "success");
    } catch {
      showToast("Could not process selected photo.", "error");
    }
  });

  const maritalSelect = container.querySelector("#prof-marital-status");
  const spouseSection = container.querySelector("#prof-spouse-section");
  const spouseInput = container.querySelector("#prof-spouse-name");
  const childrenWrapper = container.querySelector("#prof-children-wrapper");
  const childrenCountSelect = container.querySelector("#prof-children-count");
  const childrenRowsEl = container.querySelector("#prof-children-rows");

  let seededChildren = savedChildren.map((ch) => ({
    name: ch.name || "",
    gender: ch.gender || "Male",
    dob: ch.dateOfBirth || ""
  }));

  const renderProfileChildRows = () => {
    const count = Number(childrenCountSelect?.value || 0);
    if (!childrenRowsEl) return;
    const currentDom = Array.from(childrenRowsEl.querySelectorAll("[data-prof-child-idx]")).map((card) => ({
      name: card.querySelector("[data-child-name]")?.value || "",
      gender: card.querySelector("[data-child-gender]")?.value || "Male",
      dob: card.querySelector("[data-child-dob]")?.value || ""
    }));
    const source = currentDom.length > 0 ? currentDom : seededChildren;
    seededChildren = source;
    childrenRowsEl.innerHTML = Array.from({ length: count }, (_, idx) => {
      const existing = source[idx] || { name: "", gender: "Male", dob: "" };
      return `
        <div data-prof-child-idx="${idx}" style="padding:12px;border:1px solid var(--border);border-radius:12px;background:#f8fbff;" class="stack-sm">
          <div style="font-weight:700;font-size:13px;color:var(--navy-950);">Child ${idx + 1} Details</div>
          <label class="field">
            <span>Child ${idx + 1} Full Name *</span>
            <input data-child-name name="child_${idx}_name" required value="${esc(existing.name)}" placeholder="Enter child's full name" />
          </label>
          <div class="grid-2">
            <label class="field">
              <span>Gender *</span>
              <select data-child-gender name="child_${idx}_gender" required>
                <option value="Male" ${existing.gender === "Male" ? "selected" : ""}>Male</option>
                <option value="Female" ${existing.gender === "Female" ? "selected" : ""}>Female</option>
              </select>
            </label>
            <label class="field">
              <span>Date of Birth (DD/MM/YYYY)</span>
              <input data-child-dob name="child_${idx}_dob" value="${esc(existing.dob)}" placeholder="DD/MM/YYYY" />
            </label>
          </div>
        </div>
      `;
    }).join("");
  };

  const syncProfileMaritalVisibility = () => {
    const val = maritalSelect?.value || "SINGLE";
    const isMarried = val === "MARRIED";
    const canHaveChildren = val === "MARRIED" || val === "WIDOWED";
    if (spouseSection) spouseSection.style.display = isMarried ? "flex" : "none";
    if (spouseInput) spouseInput.required = isMarried;
    if (childrenWrapper) childrenWrapper.style.display = canHaveChildren ? "flex" : "none";
    if (!canHaveChildren && childrenCountSelect) {
      childrenCountSelect.value = "0";
    }
    renderProfileChildRows();
  };

  maritalSelect?.addEventListener("change", syncProfileMaritalVisibility);
  childrenCountSelect?.addEventListener("change", renderProfileChildRows);
  renderProfileChildRows();

  const baptismSelect = container.querySelector("#prof-baptism-status");
  const baptismDetailsEl = container.querySelector("#prof-baptism-details");
  baptismSelect?.addEventListener("change", () => {
    if (baptismDetailsEl) {
      baptismDetailsEl.style.display = baptismSelect.value === "BAPTIZED" ? "flex" : "none";
    }
  });

  container.querySelector("#believer-profile-form")?.addEventListener("submit", async (e) => {
    e.preventDefault();
    const btn = e.target.querySelector("button[type='submit']");
    if (btn) btn.disabled = true;
    const fd = new FormData(e.target);
    const chosenMarital = String(fd.get("maritalStatus") || "SINGLE");
    const chosenChildrenCount = chosenMarital === "SINGLE" ? 0 : Number(fd.get("childrenCount") || 0);
    const chosenChildren = [];
    for (let i = 0; i < chosenChildrenCount; i++) {
      chosenChildren.push({
        id: `child_${i + 1}`,
        name: String(fd.get(`child_${i}_name`) || "").trim(),
        gender: String(fd.get(`child_${i}_gender`) || "Male").trim(),
        dateOfBirth: String(fd.get(`child_${i}_dob`) || "").trim()
      });
    }
    const chosenGroups = fd.getAll("volunteeredGroups").map((v) => String(v).trim()).filter(Boolean);
    await actions.updateBelieverProfile({
      fullName: String(fd.get("fullName") || ""),
      phoneNumber: String(fd.get("phoneNumber") || ""),
      email: String(fd.get("email") || ""),
      gender: String(fd.get("gender") || ""),
      dateOfBirth: String(fd.get("dateOfBirth") || ""),
      occupation: String(fd.get("occupation") || ""),
      address: String(fd.get("address") || ""),
      pincode: String(fd.get("pincode") || ""),
      maritalStatus: chosenMarital,
      spouseName: chosenMarital === "MARRIED" ? String(fd.get("spouseName") || "") : "",
      weddingAnniversary: chosenMarital === "MARRIED" ? String(fd.get("weddingAnniversary") || "") : "",
      childrenCount: chosenChildrenCount,
      children: chosenChildren,
      fatherName: String(fd.get("fatherName") || ""),
      motherName: String(fd.get("motherName") || ""),
      parentsPhone: String(fd.get("parentsPhone") || ""),
      baptismStatus: String(fd.get("baptismStatus") || "NOT_BAPTIZED"),
      baptismDate: String(fd.get("baptismDate") || ""),
      baptismPlace: String(fd.get("baptismPlace") || ""),
      baptizedBy: String(fd.get("baptizedBy") || ""),
      holySpiritBaptized: fd.get("holySpiritBaptized") === "on",
      volunteeredGroups: chosenGroups,
      ministryGroup: String(fd.get("ministryGroup") || ""),
      acceptedChurchDoctrine: fd.get("acceptedChurchDoctrine") === "on",
      acceptedChurchDiscipline: fd.get("acceptedChurchDiscipline") === "on",
      committedToTitheOffering: fd.get("committedToTitheOffering") === "on",
      committedToMonthlyDues: fd.get("committedToMonthlyDues") === "on",
      profilePhotoUrl: pendingPhotoDataUri
    });
    pendingPhotoDataUri = null;
    if (btn) btn.disabled = false;
  });

  container.querySelector("#btn-add-dependent")?.addEventListener("click", () => {
    openModal(
      "Add Family Member",
      `
        <form id="modal-dep-form" class="stack">
          <label class="field">
            <span>Full Name *</span>
            <input name="name" required placeholder="Family member's name" />
          </label>
          <label class="field">
            <span>Relationship *</span>
            <select name="relationship" required>
              <option value="Spouse">Spouse</option>
              <option value="Son">Son</option>
              <option value="Daughter">Daughter</option>
              <option value="Father">Father</option>
              <option value="Mother">Mother</option>
              <option value="Other">Other</option>
            </select>
          </label>
          <label class="field">
            <span>Baptism Status</span>
            <select name="baptismStatus">
              <option value="NOT_BAPTIZED">Not Yet Baptized</option>
              <option value="BAPTIZED">Water Baptized</option>
            </select>
          </label>
          <button class="btn btn-primary btn-lg btn-full" type="submit">Add to Household</button>
        </form>
      `,
      (body) => {
        body.querySelector("#modal-dep-form")?.addEventListener("submit", async (e) => {
          e.preventDefault();
          const fd = new FormData(e.target);
          const ok = await actions.addBelieverFamilyDependent({
            name: String(fd.get("name") || ""),
            relationship: String(fd.get("relationship") || "Other"),
            baptismStatus: String(fd.get("baptismStatus") || "NOT_BAPTIZED")
          });
          if (ok) closeModal();
        });
      }
    );
  });
}
