import {
  closeModal,
  esc,
  fallbackDriveImageUrl,
  formatTimestamp,
  normalizeLogoUrl,
  openModal,
  renderAvatar,
  resolvePhotoUrl,
  statusBadge
} from "./utils.js";

export function renderUpdaterView(container, state, actions) {
  const cfg = state.churchConfig || {};
  const currentCode = Number(cfg.latestVersionCode || 1);
  const currentName = cfg.latestVersionName || "1.0";

  container.innerHTML = `
    <div class="grid-2">
      <section class="card">
        <h3 class="card-title">In-App Android APK Pop-Up Updater</h3>
        <p class="muted" style="margin:0 0 16px;">
          Publish a new release here and every GRACE AG Android phone on an older Version Code will automatically see an update pop-up on launch.
        </p>

        <form id="updater-form" class="stack-sm">
          <div class="grid-2">
            <label class="field">
              <span>Latest Version Code *</span>
              <input id="upd-code" name="latestVersionCode" type="number" min="1" max="1000000" required value="${esc(currentCode)}" />
            </label>
            <label class="field">
              <span>Latest Version Name *</span>
              <input id="upd-name" name="latestVersionName" required placeholder="1.1" maxlength="40" value="${esc(currentName)}" />
            </label>
          </div>

          <label class="field">
            <span>Direct APK Download URL *</span>
            <input id="upd-url" name="updateDownloadUrl" type="url" placeholder="https://..." maxlength="500" value="${esc(cfg.updateDownloadUrl || "")}" />
          </label>

          <div class="row-gap">
            <button id="btn-autofill-github-url" class="btn btn-outline btn-sm" type="button">
              Auto-fill GitHub Release URL for Version Name
            </button>
          </div>

          <label class="field">
            <span>What's New / Release Notes</span>
            <textarea name="updateReleaseNotes" maxlength="1000" placeholder="• Daily Bible Verse & Auto-Verse&#10;• Notification Center &amp; 6 AM Reminders&#10;• Family connections &amp; synced profile photos">${esc(cfg.updateReleaseNotes || "")}</textarea>
          </label>

          <label class="checkbox-row">
            <input type="checkbox" name="forceUpdate" ${cfg.forceUpdate ? "checked" : ""} />
            <span>Force Update (require members to update before continuing)</span>
          </label>

          <button class="btn btn-primary btn-lg" type="submit">Publish App Update Pop-Up</button>
        </form>
      </section>

      <section class="card stack-sm">
        <h3 class="card-title">Currently Broadcast Release</h3>
        <div class="switch-row">
          <div>
            <strong>Version ${esc(currentName)} (Code ${esc(currentCode)})</strong>
            <div class="muted">${cfg.forceUpdate ? "Mandatory Update Enabled" : "Optional Update Prompt"}</div>
          </div>
          ${cfg.updateDownloadUrl ? `<span class="badge badge-green">Live Pop-Up Active</span>` : `<span class="badge badge-gray">No URL Set</span>`}
        </div>
        <div class="field">
          <span>Active Download Link</span>
          <input readonly value="${esc(cfg.updateDownloadUrl || "Not configured yet")}" />
        </div>
        <div class="alert alert-info" style="margin:0;">
          <strong>Workflow Tip:</strong> Whenever you push a new version from AI Studio to GitHub, grab the link from GitHub Actions → <strong>Releases</strong>, paste it here, increment the Version Code, and click <strong>Publish</strong>.
        </div>
      </section>
    </div>
  `;

  container.querySelector("#btn-autofill-github-url")?.addEventListener("click", () => {
    const version = (container.querySelector("#upd-name")?.value || "1.1").trim();
    const urlInput = container.querySelector("#upd-url");
    if (urlInput && version) {
      urlInput.value = `https://github.com/SamuvelDurai/Grace_AG_App/releases/download/v${version}/grace-ag-v${version}.apk`;
    }
  });

  container.querySelector("#updater-form")?.addEventListener("submit", async (e) => {
    e.preventDefault();
    const fd = new FormData(e.target);
    await actions.saveChurchConfig({
      ...cfg,
      latestVersionCode: Number(fd.get("latestVersionCode") || 1),
      latestVersionName: String(fd.get("latestVersionName") || "1.0").trim(),
      updateDownloadUrl: String(fd.get("updateDownloadUrl") || "").trim(),
      updateReleaseNotes: String(fd.get("updateReleaseNotes") || "").trim(),
      forceUpdate: fd.get("forceUpdate") === "on"
    });
  });
}

export function renderChurchAndPastorsView(container, state, actions) {
  const cfg = state.churchConfig || {};
  const pastors = state.users.filter((u) => u.role === "PASTOR" || u.role === "SUPER_ADMIN");
  const currentUid = state.currentUserProfile?.uid || "";

  const believerByUid = new Map((state.believers || []).map((b) => [b.uid, b]));
  const pastorRows = pastors
    .map((p) => {
      const photo = resolvePhotoUrl(believerByUid.get(p.uid)?.profilePhotoUrl, p.photoUrl);
      const canManage = p.uid !== currentUid && p.role !== "SUPER_ADMIN";
      const approveLabel = p.accountStatus === "SUSPENDED" ? "Reactivate" : "Approve";
      return `
      <tr>
        <td>
          <div class="member-cell">
            ${renderAvatar(p.displayName || p.email, photo)}
            <div>
              <strong>${esc(p.displayName || p.email)}</strong>
              <div class="muted">${esc(p.email || "")}</div>
            </div>
          </div>
        </td>
        <td>${esc(p.phoneNumber || "—")}</td>
        <td><code>${esc(p.membershipId || "—")}</code></td>
        <td>${statusBadge(p.role)}</td>
        <td>${statusBadge(p.accountStatus)}</td>
        <td>
          <div class="row-gap" style="flex-wrap:wrap;">
            ${
              canManage && p.accountStatus !== "APPROVED"
                ? `<button class="btn btn-success btn-sm" data-pastor-approve="${esc(p.uid)}" type="button">${approveLabel}</button>`
                : ""
            }
            ${
              canManage && p.accountStatus === "APPROVED"
                ? `<button class="btn btn-outline btn-sm" data-pastor-suspend="${esc(p.uid)}" type="button">Suspend</button>`
                : ""
            }
            ${
              canManage
                ? `<button class="btn btn-danger btn-sm" data-pastor-delete="${esc(p.uid)}" type="button">Delete</button>`
                : `<span class="muted">Protected</span>`
            }
          </div>
        </td>
      </tr>
    `;
    })
    .join("");

  container.innerHTML = `
    <section class="card" style="margin-bottom:20px;">
      <div class="row-between" style="margin-bottom:12px;">
        <div>
          <h3 class="card-title">Church Logo (Google Drive Link)</h3>
          <p class="muted" style="margin:0;">
            Paste a Google Drive share link (<strong>Anyone with the link → Viewer</strong>) or HTTPS image URL. Updates live in the Android app &amp; Web Portal.
          </p>
        </div>
      </div>
      <form id="church-logo-form" class="stack-sm">
        <div style="display:flex;align-items:center;gap:16px;flex-wrap:wrap;">
          <div id="admin-logo-preview" style="width:72px;height:72px;border-radius:16px;background:#eef4ff;border:1px solid #d7e3f4;display:flex;align-items:center;justify-content:center;overflow:hidden;font-size:30px;flex-shrink:0;">✝</div>
          <label class="field" style="flex:1;min-width:240px;">
            <span>Google Drive Share Link or HTTPS Image URL</span>
            <input id="admin-logo-input" name="logoUrl" type="url" maxlength="1000" placeholder="https://drive.google.com/file/d/.../view?usp=sharing" value="${esc(cfg.logoUrl || "")}" />
          </label>
        </div>
        <div id="admin-logo-feedback" class="muted" style="font-size:12px;"></div>
        <div class="row-gap">
          <button class="btn btn-primary" type="submit">Save Church Logo</button>
          <button class="btn btn-outline" id="btn-reset-church-logo" type="button">Reset to Default</button>
        </div>
      </form>
    </section>

    <div class="grid-2" style="margin-bottom:20px;">
      <section class="card">
        <h3 class="card-title" style="margin-bottom:14px;">Church Profile &amp; Payment Settings</h3>
        <form id="church-config-form" class="stack-sm">
          <label class="field">
            <span>Church Name *</span>
            <input name="name" required maxlength="200" value="${esc(cfg.name || "GRACE AG")}" />
          </label>
          <label class="field">
            <span>Address</span>
            <input name="address" value="${esc(cfg.address || "")}" />
          </label>
          <div class="grid-2">
            <label class="field">
              <span>Phone</span>
              <input name="phone" value="${esc(cfg.phone || "")}" />
            </label>
            <label class="field">
              <span>Email</span>
              <input name="email" type="email" value="${esc(cfg.email || "")}" />
            </label>
          </div>
          <label class="field">
            <span>Service Timings</span>
            <input name="serviceTimings" placeholder="Sunday 09:00 AM • Friday 06:30 PM" value="${esc(cfg.serviceTimings || "")}" />
          </label>
          <div class="grid-2">
            <label class="field">
              <span>Monthly Family Dues (₹)</span>
              <input name="monthlyDuesAmount" type="number" min="0" max="1000000" value="${esc(cfg.monthlyDuesAmount ?? 500)}" />
            </label>
            <label class="field">
              <span>Default App Language</span>
              <select name="defaultLanguage">
                <option value="en" ${cfg.defaultLanguage !== "ta" ? "selected" : ""}>English (en)</option>
                <option value="ta" ${cfg.defaultLanguage === "ta" ? "selected" : ""}>Tamil (ta)</option>
              </select>
            </label>
          </div>
          <label class="field">
            <span>Church UPI ID (for Giving screen)</span>
            <input name="upiId" placeholder="graceag@upi" value="${esc(cfg.upiId || "")}" />
          </label>
          <label class="field">
            <span>Bank Account Details</span>
            <textarea name="bankAccountDetails" placeholder="Account Name, Number, IFSC, Branch">${esc(cfg.bankAccountDetails || "")}</textarea>
          </label>
          <button class="btn btn-primary btn-lg" type="submit">Save Church Settings</button>
        </form>
      </section>

      <section class="card stack-sm">
        <h3 class="card-title">Pre-Approve / Invite a Pastor</h3>
        <p class="muted" style="margin:0;">
          Create a verified Pastor invite below. When that pastor signs into either the Android app or this Web Portal using Google Sign-In, Email, or Phone OTP, their account is automatically promoted to <strong>PASTOR (APPROVED)</strong>.
        </p>
        <form id="pastor-invite-form" class="stack-sm">
          <label class="field">
            <span>Pastor Full Name *</span>
            <input name="displayName" required placeholder="Enter pastor full name" />
          </label>
          <label class="field">
            <span>Pastor Email Address *</span>
            <input name="email" type="email" required placeholder="pastor@gmail.com" />
          </label>
          <label class="field">
            <span>Pastor Mobile Number (10 digits or +91...) *</span>
            <input name="phoneNumber" required placeholder="+919876543210" />
          </label>
          <button class="btn btn-gold btn-lg" type="submit">Create Pastor Invite</button>
        </form>
      </section>
    </div>

    <section class="table-wrap">
      <table>
        <thead>
          <tr><th>Pastor / Admin</th><th>Phone</th><th>ID</th><th>Role</th><th>Status</th><th>Actions</th></tr>
        </thead>
        <tbody>
          ${pastorRows || `<tr><td colspan="6" class="empty-state">No pastor accounts found.</td></tr>`}
        </tbody>
      </table>
    </section>
  `;

  const logoInput = container.querySelector("#admin-logo-input");
  const logoPreview = container.querySelector("#admin-logo-preview");
  const logoFeedback = container.querySelector("#admin-logo-feedback");

  const refreshAdminLogoPreview = () => {
    if (!logoPreview || !logoFeedback) return;
    const parsed = normalizeLogoUrl(logoInput?.value || "");
    if (!parsed.ok) {
      logoFeedback.textContent = parsed.error;
      logoFeedback.style.color = "#c53030";
      logoPreview.textContent = "✝";
      return;
    }
    if (!parsed.url) {
      logoFeedback.textContent = "Using default bundled church logo.";
      logoFeedback.style.color = "#64748b";
      logoPreview.textContent = "✝";
      return;
    }
    logoFeedback.textContent = parsed.driveFileId
      ? "Google Drive link recognized & ready to save."
      : "Valid HTTPS image URL.";
    logoFeedback.style.color = "#15803d";
    logoPreview.textContent = "";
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
        logoPreview.textContent = "✝";
      }
    };
    logoPreview.appendChild(img);
  };

  refreshAdminLogoPreview();
  logoInput?.addEventListener("input", refreshAdminLogoPreview);

  container.querySelector("#church-logo-form")?.addEventListener("submit", async (e) => {
    e.preventDefault();
    await actions.updateChurchLogo(logoInput?.value || "");
  });

  container.querySelector("#btn-reset-church-logo")?.addEventListener("click", async () => {
    if (logoInput) logoInput.value = "";
    refreshAdminLogoPreview();
    await actions.updateChurchLogo("");
  });

  container.querySelectorAll("[data-pastor-approve]").forEach((btn) => {
    btn.addEventListener("click", () => {
      const target = state.users.find((u) => u.uid === btn.dataset.pastorApprove);
      if (target) actions.updateUserRoleStatus(target.uid, target.role || "PASTOR", "APPROVED");
    });
  });

  container.querySelectorAll("[data-pastor-suspend]").forEach((btn) => {
    btn.addEventListener("click", () => {
      const target = state.users.find((u) => u.uid === btn.dataset.pastorSuspend);
      if (target) actions.updateUserRoleStatus(target.uid, target.role || "PASTOR", "SUSPENDED");
    });
  });

  container.querySelectorAll("[data-pastor-delete]").forEach((btn) => {
    btn.addEventListener("click", () => {
      const target = state.users.find((u) => u.uid === btn.dataset.pastorDelete);
      if (!target) return;
      openModal(
        "Permanently Delete Pastor?",
        `
        <div class="stack-sm">
          <p style="margin:0;">
            Permanently delete <strong>${esc(target.displayName || target.email || target.uid)}</strong> (PASTOR) and revoke their Pastor invite?
          </p>
          <p class="muted" style="margin:0;">This action cannot be undone.</p>
          <div class="row-gap" style="justify-content:flex-end;margin-top:8px;">
            <button class="btn btn-outline" type="button" id="cancel-pastor-delete">Cancel</button>
            <button class="btn btn-danger" type="button" id="confirm-pastor-delete">Permanently Delete</button>
          </div>
        </div>
        `,
        (body) => {
          body.querySelector("#cancel-pastor-delete")?.addEventListener("click", closeModal);
          body.querySelector("#confirm-pastor-delete")?.addEventListener("click", async () => {
            const ok = await actions.permanentlyDeleteUser(target.uid);
            if (ok) closeModal();
          });
        }
      );
    });
  });

  container.querySelector("#church-config-form")?.addEventListener("submit", async (e) => {
    e.preventDefault();
    const fd = new FormData(e.target);
    await actions.saveChurchConfig({
      ...cfg,
      name: String(fd.get("name") || "GRACE AG").trim(),
      address: String(fd.get("address") || "").trim(),
      phone: String(fd.get("phone") || "").trim(),
      email: String(fd.get("email") || "").trim(),
      serviceTimings: String(fd.get("serviceTimings") || "").trim(),
      monthlyDuesAmount: Number(fd.get("monthlyDuesAmount") || 0),
      defaultLanguage: fd.get("defaultLanguage") === "ta" ? "ta" : "en",
      upiId: String(fd.get("upiId") || "").trim(),
      bankAccountDetails: String(fd.get("bankAccountDetails") || "").trim()
    });
  });

  container.querySelector("#pastor-invite-form")?.addEventListener("submit", async (e) => {
    e.preventDefault();
    const fd = new FormData(e.target);
    const ok = await actions.createPastorInvite({
      displayName: fd.get("displayName"),
      email: fd.get("email"),
      phoneNumber: fd.get("phoneNumber")
    });
    if (ok) e.target.reset();
  });
}

export function renderAuditLogsView(container, state) {
  const rows = state.auditLogs
    .map(
      (log) => `
      <tr>
        <td>${formatTimestamp(log.createdAt, log.timestampText)}</td>
        <td><strong>${esc(log.actorName || "Admin")}</strong></td>
        <td>${esc(log.action)}</td>
        <td>${statusBadge(log.status || "SUCCESS")}</td>
      </tr>
    `
    )
    .join("");

  container.innerHTML = `
    <div class="table-wrap">
      <table>
        <thead>
          <tr><th>Timestamp</th><th>Actor</th><th>Action</th><th>Status</th></tr>
        </thead>
        <tbody>
          ${rows || `<tr><td colspan="4" class="empty-state">No audit logs recorded yet.</td></tr>`}
        </tbody>
      </table>
    </div>
  `;
}
