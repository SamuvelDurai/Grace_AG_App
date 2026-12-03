import {
  onAuthStateChanged,
  signInWithEmailAndPassword,
  signInWithPopup,
  signOut
} from "https://www.gstatic.com/firebasejs/11.6.0/firebase-auth.js";
import {
  collection,
  deleteDoc,
  doc,
  getDoc,
  getDocs,
  limit,
  onSnapshot,
  query,
  serverTimestamp,
  setDoc,
  updateDoc,
  where
} from "https://www.gstatic.com/firebasejs/11.6.0/firebase-firestore.js";
import {
  auth,
  BOOTSTRAP_SUPER_ADMIN_EMAIL,
  db,
  DEFAULT_CHURCH_ID,
  googleProvider,
  isFirebaseConfigured
} from "./firebase-config.js";
import {
  closeModal,
  fallbackDriveImageUrl,
  friendlyErrorMessage,
  initials,
  normalizeLogoUrl,
  randomId,
  showToast
} from "./utils.js";
import { todayDateKey } from "./verses-catalog.js";
import {
  daysUntilMonthDay,
  parseFlexibleMonthDay,
  renderAnnouncementsView,
  renderBirthdaysView,
  renderDailyVerseView,
  renderEventsView,
  renderFamiliesView,
  renderGivingView,
  renderMembersView,
  renderOverviewView,
  renderPrayersView
} from "./views-pastor.js";
import {
  renderAuditLogsView,
  renderChurchAndPastorsView,
  renderUpdaterView
} from "./views-admin.js";

const ROUTE_META = {
  overview: { title: "Overview", subtitle: "Live church summary & action queue" },
  members: { title: "Members & Approvals", subtitle: "Directory, profile photos & membership approvals" },
  families: { title: "Church Families", subtitle: "Household heads, roles & linked believer accounts" },
  birthdays: { title: "Birthdays & Church Family Wishes", subtitle: "Weekly 7-day Pastor/Admin reminder & church-wide birthday wishes" },
  verses: { title: "Daily Bible Verse", subtitle: "Pastor daily verse composer & Auto-Verse automation" },
  announcements: { title: "Announcements", subtitle: "Bilingual church broadcasts synced to all phones" },
  prayers: { title: "Prayer Requests", subtitle: "Pastoral intercession queue & encouragement notes" },
  giving: { title: "Giving & Monthly Dues", subtitle: "Verify family monthly subscriptions & offerings" },
  events: { title: "Church Events", subtitle: "Schedule services, meetings & track RSVPs" },
  updater: { title: "App Update Pop-Up", subtitle: "Broadcast new Android APK releases to all members" },
  church: { title: "Church & Pastors", subtitle: "Church profile, UPI / bank details & Pastor invites" },
  audit: { title: "Audit Logs", subtitle: "Chronological security trail of administrative actions" }
};

const state = {
  route: "overview",
  currentUserProfile: null,
  churchId: DEFAULT_CHURCH_ID,
  churchConfig: { name: "GRACE AG", logoUrl: "", defaultLanguage: "en", monthlyDuesAmount: 500, latestVersionCode: 1, latestVersionName: "1.0" },
  dailyVerseConfig: { churchId: DEFAULT_CHURCH_ID, autoDailyEnabled: true, rotationHour: 6 },
  users: [],
  believers: [],
  applications: [],
  families: [],
  verses: [],
  announcements: [],
  prayers: [],
  subscriptions: [],
  offerings: [],
  events: [],
  celebrations: [],
  auditLogs: [],
  ui: {
    memberSearch: "",
    memberFilter: "ALL",
    givingTab: "subscriptions"
  }
};

let unsubscribers = [];

function clearListeners() {
  unsubscribers.forEach((fn) => {
    try { fn(); } catch { /* ignore */ }
  });
  unsubscribers = [];
}

function showAuthError(msg) {
  const el = document.getElementById("auth-error");
  if (!el) return;
  if (!msg) {
    el.classList.add("hidden");
    el.textContent = "";
  } else {
    el.textContent = msg;
    el.classList.remove("hidden");
  }
}

function applyChurchLogoToShell(rawLogoUrl) {
  const parsed = normalizeLogoUrl(rawLogoUrl);
  const resolvedUrl = parsed.ok ? parsed.url : "";
  const fallbackUrl = fallbackDriveImageUrl(resolvedUrl);

  ["auth-brand-emblem", "sidebar-brand-emblem"].forEach((id) => {
    const el = document.getElementById(id);
    if (!el) return;
    if (!resolvedUrl) {
      el.textContent = "✝";
      return;
    }
    el.textContent = "";
    const img = document.createElement("img");
    img.src = resolvedUrl;
    img.alt = `${state.churchConfig?.name || "GRACE AG"} Logo`;
    img.style.width = "100%";
    img.style.height = "100%";
    img.style.objectFit = "cover";
    img.style.borderRadius = "inherit";
    let triedFallback = false;
    img.onerror = () => {
      if (!triedFallback && fallbackUrl && img.src !== fallbackUrl) {
        triedFallback = true;
        img.src = fallbackUrl;
      } else {
        el.textContent = "✝";
      }
    };
    el.appendChild(img);
  });
}

async function recordAuditLog(action) {
  if (!auth?.currentUser) return;
  try {
    const logId = randomId("log", 12);
    const nowText = new Date().toLocaleString("en-IN", {
      day: "2-digit",
      month: "short",
      year: "numeric",
      hour: "2-digit",
      minute: "2-digit"
    });
    await setDoc(doc(db, "auditLogs", logId), {
      logId,
      churchId: state.churchId,
      action: String(action).slice(0, 480),
      actorName: state.currentUserProfile?.displayName || auth.currentUser.email || "Admin",
      actorUid: auth.currentUser.uid,
      timestampText: nowText,
      status: "SUCCESS",
      createdAt: serverTimestamp()
    });
  } catch (err) {
    console.warn("Audit log skipped:", err);
  }
}

async function resolveOrClaimPortalProfile(firebaseUser) {
  const userRef = doc(db, "users", firebaseUser.uid);
  const snap = await getDoc(userRef);
  const emailLower = (firebaseUser.email || "").trim().toLowerCase();

  if (snap.exists()) {
    const data = { uid: firebaseUser.uid, ...snap.data() };
    if ((data.role === "PASTOR" || data.role === "SUPER_ADMIN") && data.accountStatus === "APPROVED") {
      return data;
    }
    if (emailLower === BOOTSTRAP_SUPER_ADMIN_EMAIL) {
      await updateDoc(userRef, {
        role: "SUPER_ADMIN",
        accountStatus: "APPROVED",
        updatedAt: serverTimestamp()
      });
      return { ...data, role: "SUPER_ADMIN", accountStatus: "APPROVED" };
    }
    if (emailLower) {
      const inviteSnap = await getDoc(doc(db, "pastorInvites", `email_${emailLower}`));
      if (inviteSnap.exists()) {
        await updateDoc(userRef, {
          role: "PASTOR",
          accountStatus: "APPROVED",
          updatedAt: serverTimestamp()
        });
        return { ...data, role: "PASTOR", accountStatus: "APPROVED" };
      }
    }
    return data;
  }

  // No user document yet: allow bootstrap Super Admin or matching Pastor invite
  if (emailLower === BOOTSTRAP_SUPER_ADMIN_EMAIL) {
    const payload = {
      uid: firebaseUser.uid,
      displayName: firebaseUser.displayName || "Super Admin",
      email: firebaseUser.email || "",
      phoneNumber: firebaseUser.phoneNumber || "",
      role: "SUPER_ADMIN",
      churchId: DEFAULT_CHURCH_ID,
      accountStatus: "APPROVED",
      photoUrl: firebaseUser.photoURL || "",
      profileCompleted: true,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp()
    };
    await setDoc(userRef, payload);
    return payload;
  }

  if (emailLower) {
    const inviteSnap = await getDoc(doc(db, "pastorInvites", `email_${emailLower}`));
    if (inviteSnap.exists()) {
      const inv = inviteSnap.data();
      const payload = {
        uid: firebaseUser.uid,
        displayName: inv.displayName || firebaseUser.displayName || "Pastor",
        email: firebaseUser.email || inv.email || "",
        phoneNumber: inv.phoneNormalized || firebaseUser.phoneNumber || "",
        role: "PASTOR",
        churchId: inv.churchId || DEFAULT_CHURCH_ID,
        accountStatus: "APPROVED",
        membershipId: inv.membershipId || "",
        photoUrl: firebaseUser.photoURL || "",
        profileCompleted: true,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp()
      };
      await setDoc(userRef, payload);
      return payload;
    }
  }

  return null;
}

function subscribeChurchData() {
  clearListeners();
  const churchId = state.churchId;
  const isSuperAdmin = state.currentUserProfile?.role === "SUPER_ADMIN";

  const watch = (qOrRef, onNext, label) => {
    const unsub = onSnapshot(
      qOrRef,
      (snap) => {
        onNext(snap);
        updateNavBadges();
        const activeEl = document.activeElement;
        const isEditingForm =
          activeEl &&
          ["INPUT", "TEXTAREA", "SELECT"].includes(activeEl.tagName) &&
          activeEl.id !== "member-search";
        const modalOpen = !document.getElementById("modal-root")?.classList.contains("hidden");
        if (!isEditingForm && !modalOpen) {
          renderCurrentRoute();
        }
      },
      (err) => {
        console.warn(`Firestore listener (${label}):`, err.message);
      }
    );
    unsubscribers.push(unsub);
  };

  watch(doc(db, "churches", churchId), (snap) => {
    if (snap.exists()) {
      state.churchConfig = { churchId, ...snap.data() };
      const titleEl = document.getElementById("sidebar-church-name");
      if (titleEl && state.churchConfig.name) titleEl.textContent = state.churchConfig.name;
      applyChurchLogoToShell(state.churchConfig.logoUrl || "");
    }
  }, "churchConfig");

  watch(doc(db, "dailyVerseConfig", churchId), (snap) => {
    state.dailyVerseConfig = snap.exists()
      ? { churchId, ...snap.data() }
      : { churchId, autoDailyEnabled: true, rotationHour: 6 };
  }, "dailyVerseConfig");

  watch(query(collection(db, "users"), where("churchId", "==", churchId), limit(250)), (snap) => {
    state.users = snap.docs.map((d) => ({ uid: d.id, ...d.data() }))
      .sort((a, b) => (a.accountStatus === "PENDING" ? -1 : 1) - (b.accountStatus === "PENDING" ? -1 : 1));
  }, "users");

  watch(query(collection(db, "believers"), where("churchId", "==", churchId), limit(250)), (snap) => {
    state.believers = snap.docs.map((d) => ({ memberId: d.id, ...d.data() }));
  }, "believers");

  watch(query(collection(db, "membershipApplications"), where("churchId", "==", churchId), limit(100)), (snap) => {
    state.applications = snap.docs.map((d) => ({ applicationId: d.id, ...d.data() }));
  }, "applications");

  watch(query(collection(db, "families"), where("churchId", "==", churchId), limit(250)), (snap) => {
    state.families = snap.docs.map((d) => ({ familyId: d.id, ...d.data() }));
  }, "families");

  watch(query(collection(db, "bibleVerses"), where("churchId", "==", churchId), limit(60)), (snap) => {
    state.verses = snap.docs
      .map((d) => ({ verseId: d.id, ...d.data() }))
      .sort((a, b) => (b.createdAt?.seconds || 0) - (a.createdAt?.seconds || 0));
  }, "bibleVerses");

  watch(query(collection(db, "announcements"), where("churchId", "==", churchId), limit(50)), (snap) => {
    state.announcements = snap.docs
      .map((d) => ({ announcementId: d.id, ...d.data() }))
      .sort((a, b) => (b.createdAt?.seconds || 0) - (a.createdAt?.seconds || 0));
  }, "announcements");

  watch(query(collection(db, "prayerRequests"), where("churchId", "==", churchId), limit(100)), (snap) => {
    state.prayers = snap.docs
      .map((d) => ({ requestId: d.id, ...d.data() }))
      .sort((a, b) => (b.createdAt?.seconds || 0) - (a.createdAt?.seconds || 0));
  }, "prayerRequests");

  watch(query(collection(db, "subscriptions"), where("churchId", "==", churchId), limit(200)), (snap) => {
    state.subscriptions = snap.docs
      .map((d) => ({ subscriptionId: d.id, ...d.data() }))
      .sort((a, b) => (b.updatedAt?.seconds || 0) - (a.updatedAt?.seconds || 0));
  }, "subscriptions");

  watch(query(collection(db, "offerings"), where("churchId", "==", churchId), limit(200)), (snap) => {
    state.offerings = snap.docs
      .map((d) => ({ transactionId: d.id, ...d.data() }))
      .sort((a, b) => (b.createdAt?.seconds || 0) - (a.createdAt?.seconds || 0));
  }, "offerings");

  watch(query(collection(db, "events"), where("churchId", "==", churchId), limit(80)), (snap) => {
    state.events = snap.docs
      .map((d) => ({ eventId: d.id, ...d.data() }))
      .sort((a, b) => (b.updatedAt?.seconds || 0) - (a.updatedAt?.seconds || 0));
  }, "events");

  watch(query(collection(db, "churchCelebrations"), where("churchId", "==", churchId), limit(250)), (snap) => {
    state.celebrations = snap.docs
      .map((d) => ({ celebrationId: d.id, ...d.data() }))
      .sort((a, b) => daysUntilMonthDay(a.monthDay) - daysUntilMonthDay(b.monthDay));
  }, "churchCelebrations");

  if (isSuperAdmin) {
    watch(query(collection(db, "auditLogs"), where("churchId", "==", churchId), limit(100)), (snap) => {
      state.auditLogs = snap.docs
        .map((d) => ({ logId: d.id, ...d.data() }))
        .sort((a, b) => (b.createdAt?.seconds || 0) - (a.createdAt?.seconds || 0));
    }, "auditLogs");
  }
}

function updateNavBadges() {
  const setBadge = (id, count) => {
    const el = document.getElementById(id);
    if (!el) return;
    el.textContent = String(count);
    el.classList.toggle("hidden", count <= 0);
  };
  setBadge("badge-pending-members", state.users.filter((u) => u.accountStatus === "PENDING").length);
  setBadge("badge-open-prayers", state.prayers.filter((p) => p.status === "NEW" || p.status === "IN_REVIEW").length);
  setBadge(
    "badge-pending-payments",
    state.subscriptions.filter((s) => s.status === "PENDING_VERIFICATION").length +
      state.offerings.filter((o) => o.status === "PENDING").length
  );
  setBadge(
    "badge-week-birthdays",
    state.celebrations.filter((c) => {
      const d = daysUntilMonthDay(c.monthDay);
      return d >= 0 && d <= 7;
    }).length
  );
}

const actions = {
  navigate(route) {
    if (["updater", "church", "audit"].includes(route) && state.currentUserProfile?.role !== "SUPER_ADMIN") {
      return;
    }
    state.route = route;
    document.querySelectorAll(".nav-item").forEach((el) => {
      el.classList.toggle("active", el.dataset.route === route);
    });
    const meta = ROUTE_META[route] || ROUTE_META.overview;
    document.getElementById("page-title").textContent = meta.title;
    document.getElementById("page-subtitle").textContent = meta.subtitle;
    toggleMobileSidebar(false);
    renderCurrentRoute();
  },

  rerender() {
    renderCurrentRoute();
  },

  async updateUserRoleStatus(uid, role, accountStatus) {
    try {
      const actorRole = state.currentUserProfile?.role;
      const actorUid = auth.currentUser?.uid;
      const targetUser = state.users.find((u) => u.uid === uid);

      if (uid === actorUid && accountStatus !== "APPROVED") {
        throw new Error("You cannot suspend or deactivate your own account.");
      }
      if (targetUser?.role === "SUPER_ADMIN" && uid !== actorUid) {
        throw new Error("Super Admin accounts cannot be modified here.");
      }
      if (actorRole === "PASTOR") {
        if (targetUser && targetUser.role !== "BELIEVER") {
          throw new Error("Pastors can only manage Believer accounts.");
        }
        const pastorPatch = {
          accountStatus,
          updatedAt: serverTimestamp()
        };
        if (accountStatus === "APPROVED") {
          pastorPatch.profileCompleted = true;
        }
        await updateDoc(doc(db, "users", uid), pastorPatch);
      } else {
        await updateDoc(doc(db, "users", uid), {
          role,
          accountStatus,
          profileCompleted: true,
          updatedAt: serverTimestamp()
        });
      }

      const nextBelieverStatus =
        accountStatus === "APPROVED"
          ? "ACTIVE"
          : accountStatus === "SUSPENDED"
          ? "SUSPENDED"
          : accountStatus === "REJECTED"
          ? "REJECTED"
          : "PENDING";

      const bRef = doc(db, "believers", `mem_${uid}`);
      const bSnap = await getDoc(bRef);
      if (bSnap.exists()) {
        await updateDoc(bRef, { membershipStatus: nextBelieverStatus, updatedAt: serverTimestamp() });
      }
      if (accountStatus === "APPROVED" || accountStatus === "REJECTED") {
        const aRef = doc(db, "membershipApplications", uid);
        const aSnap = await getDoc(aRef);
        if (aSnap.exists()) {
          await updateDoc(aRef, {
            status: accountStatus,
            reviewedBy: auth.currentUser.uid,
            reviewedAt: serverTimestamp()
          });
        }
      }
      const effectiveRole = actorRole === "PASTOR" ? (targetUser?.role || "BELIEVER") : role;
      await recordAuditLog(`Web Portal: Updated user ${targetUser?.displayName || uid} -> ${effectiveRole} / ${accountStatus}`);
      showToast(`Member updated to ${effectiveRole} (${accountStatus})`, "success");
    } catch (err) {
      showToast(friendlyErrorMessage(err, "Unable to update member status. Please try again."), "error");
    }
  },

  async permanentlyDeleteUser(uid) {
    try {
      const actorRole = state.currentUserProfile?.role;
      const actorUid = auth.currentUser?.uid;
      const targetUser = state.users.find((u) => u.uid === uid);
      if (!targetUser) throw new Error("User record not found.");
      if (uid === actorUid) throw new Error("You cannot permanently delete your own account.");
      if (targetUser.role === "SUPER_ADMIN") throw new Error("Super Admin accounts cannot be permanently deleted.");
      if (actorRole !== "SUPER_ADMIN" && (actorRole !== "PASTOR" || targetUser.role !== "BELIEVER")) {
        throw new Error("Pastors can only permanently delete Believer accounts.");
      }

      const safeDelete = async (ref) => {
        try {
          await deleteDoc(ref);
        } catch {
          // Best-effort secondary cleanup
        }
      };

      // 1. Believer records
      await safeDelete(doc(db, "believers", `mem_${uid}`));
      try {
        const bSnap = await getDocs(
          query(collection(db, "believers"), where("churchId", "==", state.churchId), where("uid", "==", uid))
        );
        for (const d of bSnap.docs) await safeDelete(d.ref);
      } catch { /* ignore */ }

      // 2. Member lookup directory entry
      await safeDelete(doc(db, "memberLookup", uid));
      try {
        const lSnap = await getDocs(
          query(collection(db, "memberLookup"), where("churchId", "==", state.churchId), where("uid", "==", uid))
        );
        for (const d of lSnap.docs) await safeDelete(d.ref);
      } catch { /* ignore */ }

      // 3. Membership application
      await safeDelete(doc(db, "membershipApplications", uid));

      // 4. Church celebrations (birthday / anniversary)
      await safeDelete(doc(db, "churchCelebrations", `bday_${uid}`));
      await safeDelete(doc(db, "churchCelebrations", `anniv_${uid}`));
      try {
        const cSnap = await getDocs(
          query(collection(db, "churchCelebrations"), where("churchId", "==", state.churchId), where("memberUid", "==", uid))
        );
        for (const d of cSnap.docs) await safeDelete(d.ref);
      } catch { /* ignore */ }

      // 5. Prayer requests & pastoral care alerts
      try {
        const pSnap = await getDocs(
          query(collection(db, "prayerRequests"), where("churchId", "==", state.churchId), where("uid", "==", uid))
        );
        for (const d of pSnap.docs) await safeDelete(d.ref);
      } catch { /* ignore */ }
      try {
        const aSnap = await getDocs(
          query(collection(db, "pastoralCareAlerts"), where("churchId", "==", state.churchId), where("memberUid", "==", uid))
        );
        for (const d of aSnap.docs) await safeDelete(d.ref);
      } catch { /* ignore */ }

      // 6. Family links or solo household cleanup
      try {
        const famDocs = (state.families || []).filter(
          (f) =>
            f.headUid === uid ||
            (Array.isArray(f.linkedMemberUids) && f.linkedMemberUids.includes(uid)) ||
            (Array.isArray(f.dependentMembers) && f.dependentMembers.some((m) => m.linkedUid === uid))
        );
        for (const fam of famDocs) {
          const remainingLinked = (Array.isArray(fam.linkedMemberUids) ? fam.linkedMemberUids : []).filter((id) => id !== uid);
          const remainingDeps = (Array.isArray(fam.dependentMembers) ? fam.dependentMembers : []).filter((m) => m.linkedUid !== uid);
          const isSolo = remainingLinked.length === 0 && remainingDeps.length === 0;
          if (isSolo) {
            await safeDelete(doc(db, "families", fam.familyId));
          } else {
            const nextHeadUid = fam.headUid === uid ? (remainingLinked[0] || "") : fam.headUid;
            const nextHeadName =
              fam.headUid === uid
                ? (remainingDeps.find((m) => m.linkedUid === nextHeadUid)?.name || "")
                : fam.headName || "";
            await updateDoc(doc(db, "families", fam.familyId), {
              headUid: nextHeadUid,
              headName: nextHeadName,
              linkedMemberUids: remainingLinked,
              dependentMembers: remainingDeps,
              updatedAt: serverTimestamp()
            });
          }
        }
      } catch { /* ignore */ }

      // 7. Pastor invites cleanup when Super Admin deletes a Pastor
      if (actorRole === "SUPER_ADMIN" && targetUser.role === "PASTOR") {
        const emailLower = String(targetUser.email || "").trim().toLowerCase();
        if (emailLower) await safeDelete(doc(db, "pastorInvites", `email_${emailLower}`));
        const phone = String(targetUser.phoneNumber || "").trim();
        if (phone) await safeDelete(doc(db, "pastorInvites", `phone_${phone}`));
      }

      // 8. Primary user document deletion (authoritative)
      await deleteDoc(doc(db, "users", uid));

      await recordAuditLog(
        `Web Portal: Permanently deleted ${targetUser.role} account ${targetUser.displayName || targetUser.email || uid}`
      );
      showToast(`Permanently deleted ${targetUser.displayName || targetUser.email || "user"}.`, "success");
      return true;
    } catch (err) {
      showToast(friendlyErrorMessage(err, "Unable to delete user right now. Please try again."), "error");
      return false;
    }
  },

  async updateChurchLogo(rawLogoUrl) {
    try {
      const parsed = normalizeLogoUrl(rawLogoUrl);
      if (!parsed.ok) {
        showToast(parsed.error, "error");
        return false;
      }
      const ref = doc(db, "churches", state.churchId);
      try {
        await updateDoc(ref, {
          logoUrl: parsed.url,
          updatedAt: serverTimestamp()
        });
      } catch (err) {
        if (err?.code === "not-found" && state.currentUserProfile?.role === "SUPER_ADMIN") {
          await setDoc(ref, {
            churchId: state.churchId,
            name: state.churchConfig?.name || "GRACE AG",
            logoUrl: parsed.url,
            defaultLanguage: state.churchConfig?.defaultLanguage || "en",
            monthlyDuesAmount: Number(state.churchConfig?.monthlyDuesAmount ?? 500),
            updatedAt: serverTimestamp()
          }, { merge: true });
        } else {
          throw err;
        }
      }
      state.churchConfig = { ...state.churchConfig, logoUrl: parsed.url };
      applyChurchLogoToShell(parsed.url);
      await recordAuditLog(
        parsed.url
          ? "Web Portal: Updated church logo URL"
          : "Web Portal: Reset church logo to default"
      );
      showToast(
        parsed.url ? "Church logo updated across Web Portal & Android App!" : "Church logo reset to default.",
        "success"
      );
      return true;
    } catch (err) {
      showToast(friendlyErrorMessage(err, "Unable to update church logo. Please try again."), "error");
      return false;
    }
  },

  async _syncLookupFamily(membershipId, phoneNumber, familyId, familyName) {
    const patch = { familyId: familyId || "", familyName: familyName || "", updatedAt: serverTimestamp() };
    const cleanId = String(membershipId || "").trim().toUpperCase();
    if (cleanId && cleanId !== "PENDING ID") {
      try {
        await updateDoc(doc(db, "memberLookup", `id_${cleanId}`), patch);
      } catch (_) {}
    }
    const digits = String(phoneNumber || "").replace(/\D/g, "");
    if (digits.length >= 10) {
      try {
        await updateDoc(doc(db, "memberLookup", `phone_${digits.slice(-10)}`), patch);
      } catch (_) {}
    }
  },

  async _detachMemberFromOtherFamilies(memberUid, keepFamilyId) {
    const others = state.families.filter(
      (f) =>
        f.familyId !== keepFamilyId &&
        (f.headUid === memberUid ||
          (Array.isArray(f.linkedMemberUids) && f.linkedMemberUids.includes(memberUid)) ||
          (Array.isArray(f.dependentMembers) && f.dependentMembers.some((d) => d.linkedUid === memberUid)))
    );
    for (const oldFam of others) {
      const nextLinked = (Array.isArray(oldFam.linkedMemberUids) ? oldFam.linkedMemberUids : []).filter(
        (uid) => uid && uid !== memberUid
      );
      const nextDeps = (Array.isArray(oldFam.dependentMembers) ? oldFam.dependentMembers : []).filter(
        (d) => d.linkedUid !== memberUid
      );
      if (nextLinked.length === 0 && nextDeps.length === 0) {
        await deleteDoc(doc(db, "families", oldFam.familyId));
      } else {
        const nextHeadUid = oldFam.headUid === memberUid ? nextLinked[0] || "" : oldFam.headUid;
        const promoted = nextDeps.find((d) => d.linkedUid === nextHeadUid);
        const remainingDeps = nextDeps.filter((d) => !d.linkedUid || d.linkedUid !== nextHeadUid);
        const patch = {
          headUid: nextHeadUid,
          linkedMemberUids: nextLinked,
          dependentMembers: remainingDeps,
          updatedAt: serverTimestamp()
        };
        if (oldFam.headUid === memberUid && promoted) {
          patch.headName = promoted.name || "Household Head";
          patch.headPhone = promoted.phoneNumber || "";
        }
        await updateDoc(doc(db, "families", oldFam.familyId), patch);
      }
    }
  },

  async connectBelieverToFamily(familyId, memberUid, role) {
    try {
      const fam = state.families.find((f) => f.familyId === familyId);
      const user = state.users.find((u) => u.uid === memberUid);
      const believer = state.believers.find((b) => b.uid === memberUid);
      if (!fam || !user) throw new Error("Family or member record not found.");

      const promoteToHead = String(role || "").toLowerCase() === "head";
      const prevHeadUid = fam.headUid || "";
      const memberName = user.displayName || believer?.fullName || user.email || "Believer";
      const memberPhone = user.phoneNumber || believer?.phoneNumber || "";
      const memberMid = user.membershipId || believer?.membershipId || "";
      const memberPhoto = believer?.profilePhotoUrl || user.photoUrl || "";
      const famName = fam.familyName || `${fam.headName || memberName} Family`;

      const linkedSet = new Set(Array.isArray(fam.linkedMemberUids) ? fam.linkedMemberUids : []);
      if (prevHeadUid) linkedSet.add(prevHeadUid);
      linkedSet.add(memberUid);

      let deps = (Array.isArray(fam.dependentMembers) ? fam.dependentMembers : []).filter(
        (d) => d.linkedUid !== memberUid
      );

      if (promoteToHead) {
        if (prevHeadUid && prevHeadUid !== memberUid && !deps.some((d) => d.linkedUid === prevHeadUid)) {
          const prevUser = state.users.find((u) => u.uid === prevHeadUid);
          const prevBeliever = state.believers.find((b) => b.uid === prevHeadUid);
          deps.push({
            id: `linked_${prevHeadUid}`,
            name: fam.headName || prevUser?.displayName || prevBeliever?.fullName || "Former Head",
            relationship: "Family Member",
            gender: prevBeliever?.gender || "",
            baptismStatus: prevBeliever?.baptismStatus || "BAPTIZED",
            linkedUid: prevHeadUid,
            membershipId: prevUser?.membershipId || prevBeliever?.membershipId || "",
            phoneNumber: fam.headPhone || prevUser?.phoneNumber || "",
            profilePhotoUrl: prevBeliever?.profilePhotoUrl || prevUser?.photoUrl || ""
          });
        }
      } else {
        deps.push({
          id: `linked_${memberUid}`,
          name: memberName,
          relationship: role || "Family Member",
          gender: believer?.gender || "",
          baptismStatus: believer?.baptismStatus || "NOT_BAPTIZED",
          linkedUid: memberUid,
          membershipId: memberMid,
          phoneNumber: memberPhone,
          profilePhotoUrl: memberPhoto
        });
      }

      const famUpdate = {
        familyId: fam.familyId,
        churchId: fam.churchId || state.churchId,
        familyName: famName,
        headUid: promoteToHead || !prevHeadUid ? memberUid : prevHeadUid,
        headName: promoteToHead || !prevHeadUid ? memberName : fam.headName || "",
        headPhone: promoteToHead || !prevHeadUid ? memberPhone : fam.headPhone || "",
        dependentMembers: deps,
        linkedMemberUids: Array.from(linkedSet),
        sharedSubscriptionStatus: fam.sharedSubscriptionStatus || "PENDING",
        updatedAt: serverTimestamp()
      };

      await setDoc(doc(db, "families", familyId), famUpdate, { merge: true });
      await actions._detachMemberFromOtherFamilies(memberUid, familyId);

      await updateDoc(doc(db, "users", memberUid), { familyId, updatedAt: serverTimestamp() });
      await setDoc(
        doc(db, "believers", `mem_${memberUid}`),
        {
          uid: memberUid,
          churchId: state.churchId,
          familyId,
          familyName: famName,
          familyRole: promoteToHead || !prevHeadUid ? "FAMILY_HEAD" : "FAMILY_MEMBER",
          updatedAt: serverTimestamp()
        },
        { merge: true }
      );
      if (promoteToHead && prevHeadUid && prevHeadUid !== memberUid) {
        await setDoc(
          doc(db, "believers", `mem_${prevHeadUid}`),
          { familyRole: "FAMILY_MEMBER", updatedAt: serverTimestamp() },
          { merge: true }
        );
      }
      await actions._syncLookupFamily(memberMid, memberPhone, familyId, famName);
      await recordAuditLog(`Web Portal: Connected ${memberName} as ${role} in family ${famName}`);
      showToast(`${memberName} connected as ${role} (duplicate solo family cleaned)`, "success");
    } catch (err) {
      showToast(friendlyErrorMessage(err, "Unable to update family. Please try again."), "error");
    }
  },

  async updateFamilyMemberRole(familyId, entryId, linkedUid, newRole) {
    try {
      const fam = state.families.find((f) => f.familyId === familyId);
      if (!fam) throw new Error("Family not found.");
      const cleanRole = String(newRole || "Family Member").trim() || "Family Member";
      const promoteToHead = cleanRole.toLowerCase() === "head" && Boolean(linkedUid);
      const deps = Array.isArray(fam.dependentMembers) ? [...fam.dependentMembers] : [];
      const target = deps.find((d) => d.id === entryId || (linkedUid && d.linkedUid === linkedUid));
      if (!target) throw new Error("Family member entry not found.");

      if (promoteToHead) {
        const prevHeadUid = fam.headUid || "";
        const remaining = deps.filter((d) => d.id !== target.id && d.linkedUid !== linkedUid);
        if (prevHeadUid && prevHeadUid !== linkedUid && !remaining.some((d) => d.linkedUid === prevHeadUid)) {
          const prevUser = state.users.find((u) => u.uid === prevHeadUid);
          const prevBeliever = state.believers.find((b) => b.uid === prevHeadUid);
          remaining.push({
            id: `linked_${prevHeadUid}`,
            name: fam.headName || prevUser?.displayName || "Former Head",
            relationship: "Family Member",
            linkedUid: prevHeadUid,
            membershipId: prevUser?.membershipId || prevBeliever?.membershipId || "",
            phoneNumber: fam.headPhone || prevUser?.phoneNumber || "",
            profilePhotoUrl: prevBeliever?.profilePhotoUrl || prevUser?.photoUrl || ""
          });
        }
        const linkedSet = new Set(Array.isArray(fam.linkedMemberUids) ? fam.linkedMemberUids : []);
        linkedSet.add(linkedUid);
        if (prevHeadUid) linkedSet.add(prevHeadUid);

        await updateDoc(doc(db, "families", familyId), {
          headUid: linkedUid,
          headName: target.name || "Household Head",
          headPhone: target.phoneNumber || "",
          dependentMembers: remaining,
          linkedMemberUids: Array.from(linkedSet),
          updatedAt: serverTimestamp()
        });
        await setDoc(
          doc(db, "believers", `mem_${linkedUid}`),
          { familyRole: "FAMILY_HEAD", updatedAt: serverTimestamp() },
          { merge: true }
        );
        if (prevHeadUid && prevHeadUid !== linkedUid) {
          await setDoc(
            doc(db, "believers", `mem_${prevHeadUid}`),
            { familyRole: "FAMILY_MEMBER", updatedAt: serverTimestamp() },
            { merge: true }
          );
        }
        await recordAuditLog(`Web Portal: Transferred Household Head of ${fam.familyName || familyId} to ${target.name}`);
        showToast(`${target.name} is now Household Head`, "success");
      } else {
        const updatedDeps = deps.map((d) => (d.id === target.id ? { ...d, relationship: cleanRole } : d));
        await updateDoc(doc(db, "families", familyId), {
          dependentMembers: updatedDeps,
          updatedAt: serverTimestamp()
        });
        await recordAuditLog(`Web Portal: Updated ${target.name}'s role to ${cleanRole} in ${fam.familyName || familyId}`);
        showToast(`Updated ${target.name}'s role to ${cleanRole}`, "success");
      }
    } catch (err) {
      showToast(friendlyErrorMessage(err, "Unable to update role. Please try again."), "error");
    }
  },

  async removeMemberFromFamily(familyId, entryId, linkedUid) {
    try {
      const fam = state.families.find((f) => f.familyId === familyId);
      if (!fam) throw new Error("Family not found.");
      const deps = (Array.isArray(fam.dependentMembers) ? fam.dependentMembers : []).filter(
        (d) => d.id !== entryId && (!linkedUid || d.linkedUid !== linkedUid)
      );
      const linked = (Array.isArray(fam.linkedMemberUids) ? fam.linkedMemberUids : []).filter(
        (uid) => !linkedUid || uid !== linkedUid || uid === fam.headUid
      );
      await updateDoc(doc(db, "families", familyId), {
        dependentMembers: deps,
        linkedMemberUids: linked,
        updatedAt: serverTimestamp()
      });
      if (linkedUid && linkedUid !== fam.headUid) {
        const user = state.users.find((u) => u.uid === linkedUid);
        const believer = state.believers.find((b) => b.uid === linkedUid);
        await updateDoc(doc(db, "users", linkedUid), { familyId: "", updatedAt: serverTimestamp() });
        await setDoc(
          doc(db, "believers", `mem_${linkedUid}`),
          { familyId: "", familyName: "", familyRole: "INDIVIDUAL", updatedAt: serverTimestamp() },
          { merge: true }
        );
        await actions._syncLookupFamily(user?.membershipId || believer?.membershipId, user?.phoneNumber || believer?.phoneNumber, "", "");
      }
      await recordAuditLog(`Web Portal: Removed member from family ${fam.familyName || familyId}`);
      showToast("Member removed from family (switched to Individual)", "success");
    } catch (err) {
      showToast(friendlyErrorMessage(err, "Unable to remove member. Please try again."), "error");
    }
  },

  async deleteFamily(familyId) {
    try {
      const fam = state.families.find((f) => f.familyId === familyId);
      await deleteDoc(doc(db, "families", familyId));
      const affectedUids = new Set([
        ...(Array.isArray(fam?.linkedMemberUids) ? fam.linkedMemberUids : []),
        ...(fam?.headUid ? [fam.headUid] : [])
      ]);
      for (const uid of affectedUids) {
        const u = state.users.find((x) => x.uid === uid);
        if (u && u.familyId === familyId) {
          try {
            await updateDoc(doc(db, "users", uid), { familyId: "", updatedAt: serverTimestamp() });
            await setDoc(
              doc(db, "believers", `mem_${uid}`),
              { familyId: "", familyName: "", familyRole: "INDIVIDUAL", updatedAt: serverTimestamp() },
              { merge: true }
            );
          } catch (_) {}
        }
      }
      await recordAuditLog(`Web Portal: Deleted household ${fam?.familyName || familyId}`);
      showToast(`Deleted household ${fam?.familyName || familyId}`, "success");
    } catch (err) {
      showToast(friendlyErrorMessage(err, "Unable to delete family. Please try again."), "error");
    }
  },

  async cleanupDuplicateFamilies() {
    try {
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

      const deleted = new Set();
      let cleaned = 0;

      for (const fam of state.families) {
        const linked = Array.isArray(fam.linkedMemberUids) ? fam.linkedMemberUids : [];
        const deps = Array.isArray(fam.dependentMembers) ? fam.dependentMembers : [];
        if (!fam.headUid && linked.length === 0 && deps.length === 0) {
          await deleteDoc(doc(db, "families", fam.familyId));
          deleted.add(fam.familyId);
          cleaned++;
        }
      }

      for (const [uid, fams] of uidToFams.entries()) {
        const active = fams.filter((f) => !deleted.has(f.familyId));
        if (active.length < 2) continue;
        const joinedShared = active.filter((f) => f.headUid && f.headUid !== uid);
        const multiMember = active.filter(
          (f) => (Array.isArray(f.dependentMembers) && f.dependentMembers.length > 0) || (Array.isArray(f.linkedMemberUids) && f.linkedMemberUids.length > 1)
        );
        const best = joinedShared[0] || multiMember[0] || active[0];
        for (const other of active) {
          if (other.familyId === best.familyId) continue;
          const otherLinked = (Array.isArray(other.linkedMemberUids) ? other.linkedMemberUids : []).filter((x) => x && x !== uid);
          const otherDeps = (Array.isArray(other.dependentMembers) ? other.dependentMembers : []).filter((d) => d.linkedUid !== uid);
          if (otherLinked.length === 0 && otherDeps.length === 0) {
            await deleteDoc(doc(db, "families", other.familyId));
            deleted.add(other.familyId);
            cleaned++;
          }
        }
        await updateDoc(doc(db, "users", uid), { familyId: best.familyId, updatedAt: serverTimestamp() });
        await setDoc(
          doc(db, "believers", `mem_${uid}`),
          {
            familyId: best.familyId,
            familyName: best.familyName || `${best.headName || "Church"} Family`,
            familyRole: best.headUid === uid ? "FAMILY_HEAD" : "FAMILY_MEMBER",
            updatedAt: serverTimestamp()
          },
          { merge: true }
        );
      }

      await recordAuditLog(`Web Portal: Cleaned up ${cleaned} duplicate/empty family record(s)`);
      showToast(
        cleaned > 0 ? `Cleaned up ${cleaned} duplicate/empty family record(s)!` : "All church families are already clean!",
        "success"
      );
    } catch (err) {
      showToast(friendlyErrorMessage(err, "Unable to clean up duplicate families. Please try again."), "error");
    }
  },

  async setAutoDailyVerse(enabled) {
    try {
      await setDoc(
        doc(db, "dailyVerseConfig", state.churchId),
        {
          churchId: state.churchId,
          autoDailyEnabled: Boolean(enabled),
          rotationHour: 6,
          updatedByName: state.currentUserProfile?.displayName || "Pastor",
          updatedByUid: auth.currentUser.uid,
          updatedAt: serverTimestamp()
        },
        { merge: true }
      );
      await recordAuditLog(`Web Portal: ${enabled ? "Enabled" : "Paused"} Auto Daily Bible Verse`);
      showToast(`Auto Daily Verse ${enabled ? "enabled" : "paused"}`, "success");
    } catch (err) {
      showToast(friendlyErrorMessage(err, "Could not update Auto-Verse setting. Please try again."), "error");
    }
  },

  async publishVerse({ bookReference, textEnglish, textTamil, devotionalEnglish, pinForToday }) {
    try {
      const cleanRef = String(bookReference || "").trim();
      const cleanEn = String(textEnglish || "").trim();
      const cleanTa = String(textTamil || "").trim() || cleanEn;
      const verseId = randomId("verse", 12);
      const pinKey = pinForToday ? todayDateKey() : "";
      await setDoc(doc(db, "bibleVerses", verseId), {
        verseId,
        churchId: state.churchId,
        bookReference: cleanRef,
        textEnglish: cleanEn,
        textTamil: cleanTa,
        devotionalEnglish: String(devotionalEnglish || "").trim(),
        devotionalTamil: String(devotionalEnglish || "").trim(),
        translationSource: "NKJV / Tamil BSI",
        scheduledDate: pinForToday ? `Pinned Today (${pinKey})` : "Pastor Collection",
        pinDateKey: pinKey,
        publishedByPastor: state.currentUserProfile?.displayName || "Senior Pastor",
        createdAt: serverTimestamp()
      });
      await recordAuditLog(`Web Portal: Published Daily Verse ${cleanRef}`);
      showToast(`Daily verse "${cleanRef}" published!`, "success");
      return true;
    } catch (err) {
      showToast(friendlyErrorMessage(err, "Failed to publish verse. Please try again."), "error");
      return false;
    }
  },

  async deleteVerse(verseId) {
    try {
      await deleteDoc(doc(db, "bibleVerses", verseId));
      showToast("Bible verse deleted.", "success");
    } catch (err) {
      showToast(friendlyErrorMessage(err, "Failed to delete verse. Please try again."), "error");
    }
  },

  async publishAnnouncement({ category, titleEnglish, titleTamil, bodyEnglish, bodyTamil }) {
    try {
      const announcementId = randomId("ann", 8);
      const titleEn = String(titleEnglish || "").trim();
      const bodyEn = String(bodyEnglish || "").trim();
      await setDoc(doc(db, "announcements", announcementId), {
        announcementId,
        churchId: state.churchId,
        titleEnglish: titleEn,
        titleTamil: String(titleTamil || "").trim() || titleEn,
        bodyEnglish: bodyEn,
        bodyTamil: String(bodyTamil || "").trim() || bodyEn,
        category: category || "GENERAL",
        publishDate: "Just now",
        expiryDate: "",
        isEmergency: category === "EMERGENCY",
        authorName: state.currentUserProfile?.displayName || "Pastor",
        targetGroup: "ALL",
        createdBy: auth.currentUser.uid,
        createdAt: serverTimestamp()
      });
      await recordAuditLog(`Web Portal: Published announcement "${titleEn}"`);
      showToast("Announcement broadcast to all members!", "success");
      return true;
    } catch (err) {
      showToast(friendlyErrorMessage(err, "Failed to publish announcement. Please try again."), "error");
      return false;
    }
  },

  async deleteAnnouncement(announcementId) {
    try {
      await deleteDoc(doc(db, "announcements", announcementId));
      showToast("Announcement removed.", "success");
    } catch (err) {
      showToast(friendlyErrorMessage(err, "Failed to delete announcement. Please try again."), "error");
    }
  },

  async updatePrayerRequest(requestId, status, pastoralNote) {
    try {
      const todayLabel = new Date().toLocaleDateString("en-IN", { day: "2-digit", month: "short", year: "numeric" });
      await updateDoc(doc(db, "prayerRequests", requestId), {
        status,
        pastoralNote: String(pastoralNote || "").trim(),
        pastoralResponseDate: todayLabel,
        updatedAt: serverTimestamp()
      });
      showToast("Prayer request response saved.", "success");
    } catch (err) {
      showToast(friendlyErrorMessage(err, "Failed to save response. Please try again."), "error");
    }
  },

  async verifySubscription(subscriptionId, approve) {
    try {
      const sub = state.subscriptions.find((s) => s.subscriptionId === subscriptionId);
      if (!sub) return;
      const todayLabel = new Date().toLocaleDateString("en-IN", { day: "2-digit", month: "short", year: "numeric" });
      if (approve) {
        const receipt = sub.receiptNumber || `GAG-SUB-${Date.now().toString().slice(-6)}`;
        await updateDoc(doc(db, "subscriptions", subscriptionId), {
          status: "PAID",
          amountPaid: Number(sub.amountDue || 0),
          paidDate: sub.paidDate || todayLabel,
          paymentMethod: sub.paymentMethod || "CASH_VERIFIED",
          receiptNumber: receipt,
          updatedAt: serverTimestamp()
        });
        if (sub.familyId) {
          await setDoc(
            doc(db, "families", sub.familyId),
            { sharedSubscriptionStatus: "PAID", lastPaidDate: todayLabel, lastPaidMonthYear: sub.monthYear || "", updatedAt: serverTimestamp() },
            { merge: true }
          );
        }
        await recordAuditLog(`Web Portal: Verified monthly dues PAID for ${sub.familyName || sub.memberName}`);
        showToast("Monthly family subscription marked PAID!", "success");
      } else {
        await updateDoc(doc(db, "subscriptions", subscriptionId), {
          status: "PENDING",
          amountPaid: 0,
          paidDate: "",
          transactionReference: "",
          updatedAt: serverTimestamp()
        });
        if (sub.familyId) {
          await setDoc(
            doc(db, "families", sub.familyId),
            { sharedSubscriptionStatus: "PENDING", updatedAt: serverTimestamp() },
            { merge: true }
          );
        }
        showToast("Payment claim returned to PENDING.", "info");
      }
    } catch (err) {
      showToast(friendlyErrorMessage(err, "Verification failed. Please try again."), "error");
    }
  },

  async verifyOffering(transactionId, nextStatus) {
    try {
      const off = state.offerings.find((o) => o.transactionId === transactionId);
      if (!off) return;
      await updateDoc(doc(db, "offerings", transactionId), {
        status: nextStatus,
        receiptNumber: off.receiptNumber || `GAG-OFF-${Date.now().toString().slice(-6)}`,
        updatedAt: serverTimestamp()
      });
      await recordAuditLog(`Web Portal: Marked offering ${transactionId} as ${nextStatus}`);
      showToast(`Offering marked ${nextStatus}`, "success");
    } catch (err) {
      showToast(friendlyErrorMessage(err, "Failed to update offering. Please try again."), "error");
    }
  },

  async createEvent(payload) {
    try {
      const eventId = randomId("ev", 8);
      const titleEn = String(payload.titleEnglish || "").trim();
      await setDoc(doc(db, "events", eventId), {
        eventId,
        churchId: state.churchId,
        titleEnglish: titleEn,
        titleTamil: String(payload.titleTamil || "").trim() || titleEn,
        descriptionEnglish: String(payload.descriptionEnglish || "").trim(),
        descriptionTamil: String(payload.descriptionEnglish || "").trim(),
        eventDate: String(payload.eventDate || "").trim(),
        startTime: String(payload.startTime || "").trim(),
        endTime: "",
        venue: String(payload.venue || "").trim(),
        capacity: Math.max(1, Math.min(10000, Math.round(Number(payload.capacity || 300)))),
        registeredCount: 0,
        attendeeIds: [],
        organizer: state.currentUserProfile?.displayName || "Church Leadership",
        category: payload.category || "SUNDAY_SERVICE",
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp()
      });
      await recordAuditLog(`Web Portal: Created event "${titleEn}"`);
      showToast(`Event "${titleEn}" published!`, "success");
      return true;
    } catch (err) {
      showToast(friendlyErrorMessage(err, "Failed to create event. Please try again."), "error");
      return false;
    }
  },

  async deleteEvent(eventId) {
    try {
      await deleteDoc(doc(db, "events", eventId));
      showToast("Event deleted.", "success");
    } catch (err) {
      showToast(friendlyErrorMessage(err, "Failed to delete event. Please try again."), "error");
    }
  },

  async saveCelebration({ memberName, rawDate, type = "BIRTHDAY", memberUid = "", profilePhotoUrl = "" }) {
    try {
      const cleanName = String(memberName || "").trim();
      if (!cleanName) throw new Error("Member name is required.");
      const parsed = parseFlexibleMonthDay(rawDate);
      if (!parsed) throw new Error("Enter a valid date like 19 Nov, 19/11/1995, or 1995-11-19.");

      const safeType = type === "WEDDING_ANNIVERSARY" ? "WEDDING_ANNIVERSARY" : "BIRTHDAY";
      const prefix = safeType === "BIRTHDAY" ? "bday" : "anniv";
      const cleanUid = String(memberUid || "").trim() || randomId("custom", 8);
      const celebrationId = `${prefix}_${cleanUid}`;
      const docRef = doc(db, "churchCelebrations", celebrationId);
      const existingSnap = await getDoc(docRef);

      const payload = {
        celebrationId,
        churchId: state.churchId,
        memberUid: cleanUid,
        memberName: cleanName.slice(0, 150),
        profilePhotoUrl: String(profilePhotoUrl || "").trim(),
        type: safeType,
        monthDay: parsed.monthDay,
        displayDate: parsed.displayDate,
        updatedAt: serverTimestamp()
      };
      if (!existingSnap.exists()) {
        payload.wishCount = 0;
        payload.wishedByUids = [];
        payload.recentWishes = [];
      }

      await setDoc(docRef, payload, { merge: true });
      await recordAuditLog(`Web Portal: Saved ${safeType} for ${cleanName} (${parsed.displayDate})`);
      showToast(`Saved ${safeType === "BIRTHDAY" ? "birthday" : "anniversary"} for ${cleanName}!`, "success");
      return true;
    } catch (err) {
      showToast(friendlyErrorMessage(err, "Could not save celebration. Please try again."), "error");
      return false;
    }
  },

  async sendBirthdayWish(celebrationId, message) {
    try {
      const cleanMessage = String(message || "").trim();
      if (!cleanMessage) throw new Error("Wish message cannot be empty.");
      const docRef = doc(db, "churchCelebrations", celebrationId);
      const snap = await getDoc(docRef);
      if (!snap.exists()) throw new Error("Celebration record not found.");
      const current = snap.data();
      const senderUid = auth.currentUser.uid;
      const senderName = state.currentUserProfile?.displayName || "Pastor";
      const timeText = new Date().toLocaleString("en-IN", {
        day: "2-digit",
        month: "short",
        hour: "2-digit",
        minute: "2-digit"
      });
      const existingUids = Array.isArray(current.wishedByUids) ? current.wishedByUids : [];
      const nextUids = Array.from(new Set([...existingUids, senderUid]));
      const existingWishes = Array.isArray(current.recentWishes) ? current.recentWishes : [];
      const nextWishes = [
        {
          senderUid,
          senderName,
          message: cleanMessage.slice(0, 280),
          createdAtText: timeText
        },
        ...existingWishes.filter((w) => w.senderUid !== senderUid)
      ].slice(0, 25);

      await updateDoc(docRef, {
        wishCount: nextUids.length,
        wishedByUids: nextUids,
        recentWishes: nextWishes,
        updatedAt: serverTimestamp()
      });
      showToast(`Church blessing posted for ${current.memberName || "member"}!`, "success");
      return true;
    } catch (err) {
      showToast(friendlyErrorMessage(err, "Could not post wish. Please try again."), "error");
      return false;
    }
  },

  async deleteCelebration(celebrationId) {
    try {
      await deleteDoc(doc(db, "churchCelebrations", celebrationId));
      showToast("Celebration removed.", "success");
    } catch (err) {
      showToast(friendlyErrorMessage(err, "Failed to delete celebration. Please try again."), "error");
    }
  },

  async syncAllBelieverBirthdays() {
    try {
      const userByUid = new Map(state.users.map((u) => [u.uid, u]));
      let synced = 0;
      for (const b of state.believers) {
        if (!b.uid || !b.dateOfBirth) continue;
        const parsed = parseFlexibleMonthDay(b.dateOfBirth);
        if (!parsed) continue;
        const celebrationId = `bday_${b.uid}`;
        const docRef = doc(db, "churchCelebrations", celebrationId);
        const existingSnap = await getDoc(docRef);
        const u = userByUid.get(b.uid);
        const payload = {
          celebrationId,
          churchId: b.churchId || state.churchId,
          memberUid: b.uid,
          memberName: String(b.fullName || u?.displayName || "Church Member").trim().slice(0, 150),
          profilePhotoUrl: b.profilePhotoUrl || u?.photoUrl || "",
          type: "BIRTHDAY",
          monthDay: parsed.monthDay,
          displayDate: parsed.displayDate,
          updatedAt: serverTimestamp()
        };
        if (!existingSnap.exists()) {
          payload.wishCount = 0;
          payload.wishedByUids = [];
          payload.recentWishes = [];
        }
        await setDoc(docRef, payload, { merge: true });
        synced += 1;
      }
      await recordAuditLog(`Web Portal: Synced ${synced} member DOB(s) into Church Birthdays`);
      showToast(
        synced > 0
          ? `Synced ${synced} member birthday(s) from believer profiles!`
          : "No believer profiles have a Date of Birth saved yet.",
        synced > 0 ? "success" : "info"
      );
    } catch (err) {
      showToast(friendlyErrorMessage(err, "Sync failed. Please try again."), "error");
    }
  },

  async saveChurchConfig(config) {
    try {
      const normalized = {
        churchId: state.churchId,
        name: String(config.name || "GRACE AG").trim(),
        logoUrl: config.logoUrl !== undefined ? String(config.logoUrl).trim() : (state.churchConfig?.logoUrl || ""),
        address: String(config.address || "").trim(),
        phone: String(config.phone || "").trim(),
        email: String(config.email || "").trim(),
        defaultLanguage: config.defaultLanguage === "ta" ? "ta" : "en",
        serviceTimings: String(config.serviceTimings || "").trim(),
        monthlyDuesAmount: Math.max(0, Number(config.monthlyDuesAmount || 0)),
        upiId: String(config.upiId || "").trim(),
        bankAccountDetails: String(config.bankAccountDetails || "").trim(),
        latestVersionCode: Math.max(1, Math.round(Number(config.latestVersionCode || 1))),
        latestVersionName: String(config.latestVersionName || "1.0").trim(),
        updateDownloadUrl: String(config.updateDownloadUrl || "").trim(),
        updateReleaseNotes: String(config.updateReleaseNotes || "").trim(),
        forceUpdate: Boolean(config.forceUpdate),
        updatedAt: serverTimestamp()
      };
      await setDoc(doc(db, "churches", state.churchId), normalized, { merge: true });
      await recordAuditLog(
        `Web Portal: Saved church settings (${normalized.name}) & APK release v${normalized.latestVersionName} (${normalized.latestVersionCode})`
      );
      showToast("Church configuration & App Updater saved!", "success");
    } catch (err) {
      showToast(friendlyErrorMessage(err, "Failed to save settings. Please try again."), "error");
    }
  },

  async createPastorInvite({ displayName, email, phoneNumber }) {
    try {
      const cleanName = String(displayName || "").trim();
      const cleanEmail = String(email || "").trim();
      const emailLower = cleanEmail.toLowerCase();
      const digits = String(phoneNumber || "").replace(/\D/g, "");
      const phoneNormalized = String(phoneNumber || "").trim().startsWith("+")
        ? `+${digits}`
        : digits.length >= 10
        ? `+91${digits.slice(-10)}`
        : String(phoneNumber || "").trim();

      const payload = {
        inviteId: `email_${emailLower}`,
        churchId: state.churchId,
        displayName: cleanName,
        email: cleanEmail,
        emailLower,
        phoneNormalized,
        role: "PASTOR",
        accountStatus: "APPROVED",
        membershipId: `GAG-P-${new Date().getFullYear()}-${String(Math.floor(100 + Math.random() * 900))}`,
        createdBy: auth.currentUser.uid,
        createdAt: serverTimestamp()
      };

      await setDoc(doc(db, "pastorInvites", `email_${emailLower}`), payload);
      if (phoneNormalized.startsWith("+")) {
        await setDoc(doc(db, "pastorInvites", `phone_${phoneNormalized}`), {
          ...payload,
          inviteId: `phone_${phoneNormalized}`
        });
      }

      const existing = state.users.find((u) => (u.email || "").toLowerCase() === emailLower);
      if (existing) {
        await updateDoc(doc(db, "users", existing.uid), {
          role: "PASTOR",
          accountStatus: "APPROVED",
          displayName: cleanName,
          phoneNumber: phoneNormalized,
          updatedAt: serverTimestamp()
        });
      }

      await recordAuditLog(`Web Portal: Created Pastor invite for ${cleanName} (${cleanEmail})`);
      showToast(`Pastor invite created for ${cleanName}!`, "success");
      return true;
    } catch (err) {
      showToast(friendlyErrorMessage(err, "Failed to create pastor invite. Please try again."), "error");
      return false;
    }
  }
};

function renderCurrentRoute() {
  const container = document.getElementById("page-content");
  if (!container || !state.currentUserProfile) return;

  switch (state.route) {
    case "overview": return renderOverviewView(container, state, actions);
    case "members": return renderMembersView(container, state, actions);
    case "families": return renderFamiliesView(container, state, actions);
    case "birthdays": return renderBirthdaysView(container, state, actions);
    case "verses": return renderDailyVerseView(container, state, actions);
    case "announcements": return renderAnnouncementsView(container, state, actions);
    case "prayers": return renderPrayersView(container, state, actions);
    case "giving": return renderGivingView(container, state, actions);
    case "events": return renderEventsView(container, state, actions);
    case "updater": return renderUpdaterView(container, state, actions);
    case "church": return renderChurchAndPastorsView(container, state, actions);
    case "audit": return renderAuditLogsView(container, state);
    default: return renderOverviewView(container, state, actions);
  }
}

function toggleMobileSidebar(open) {
  const sidebar = document.getElementById("sidebar");
  const backdrop = document.getElementById("sidebar-backdrop");
  sidebar?.classList.toggle("open", open);
  backdrop?.classList.toggle("hidden", !open);
}

function bindShellControls() {
  document.querySelectorAll(".nav-item").forEach((btn) => {
    btn.addEventListener("click", () => actions.navigate(btn.dataset.route));
  });

  document.getElementById("btn-open-sidebar")?.addEventListener("click", () => toggleMobileSidebar(true));
  document.getElementById("btn-close-sidebar")?.addEventListener("click", () => toggleMobileSidebar(false));
  document.getElementById("sidebar-backdrop")?.addEventListener("click", () => toggleMobileSidebar(false));
  document.getElementById("btn-close-modal")?.addEventListener("click", closeModal);
  document.getElementById("modal-root")?.addEventListener("click", (e) => {
    if (e.target.id === "modal-root") closeModal();
  });

  document.getElementById("btn-signout")?.addEventListener("click", async () => {
    clearListeners();
    await signOut(auth);
  });

  document.getElementById("btn-google-signin")?.addEventListener("click", async () => {
    showAuthError("");
    try {
      await signInWithPopup(auth, googleProvider);
    } catch (err) {
      showAuthError(friendlyErrorMessage(err, "Google Sign-In could not be completed. Please try again."));
    }
  });

  document.getElementById("email-login-form")?.addEventListener("submit", async (e) => {
    e.preventDefault();
    showAuthError("");
    const email = document.getElementById("login-email").value.trim();
    const password = document.getElementById("login-password").value;
    try {
      await signInWithEmailAndPassword(auth, email, password);
    } catch (err) {
      showAuthError(friendlyErrorMessage(err, "Invalid email or password. Please try again."));
    }
  });
}

function boot() {
  bindShellControls();

  if (!isFirebaseConfigured) {
    const warn = document.getElementById("config-warning");
    warn.innerHTML =
      "<strong>Firebase web config not injected yet.</strong> Make sure <code>GOOGLE_SERVICES_JSON</code> is added in GitHub Repository Secrets and deploy via the <strong>Deploy Web Portal</strong> GitHub Action.";
    warn.classList.remove("hidden");
    document.getElementById("btn-google-signin").disabled = true;
    document.getElementById("btn-email-signin").disabled = true;
    return;
  }

  // Pre-load public church branding (name & logo) for the sign-in screen
  getDoc(doc(db, "churches", DEFAULT_CHURCH_ID))
    .then((snap) => {
      if (snap.exists()) {
        const cfg = snap.data();
        state.churchConfig = { ...state.churchConfig, ...cfg };
        applyChurchLogoToShell(cfg.logoUrl || "");
      }
    })
    .catch(() => { /* ignore pre-auth fetch error */ });

  onAuthStateChanged(auth, async (firebaseUser) => {
    const authScreen = document.getElementById("auth-screen");
    const appShell = document.getElementById("app-shell");

    if (!firebaseUser) {
      clearListeners();
      state.currentUserProfile = null;
      appShell.classList.add("hidden");
      authScreen.classList.remove("hidden");
      return;
    }

    try {
      const profile = await resolveOrClaimPortalProfile(firebaseUser);
      const allowed =
        profile &&
        (profile.role === "PASTOR" || profile.role === "SUPER_ADMIN") &&
        profile.accountStatus === "APPROVED";

      if (!allowed) {
        await signOut(auth);
        showAuthError(
          "Access denied. Only approved Pastors and Super Admins can sign into this Web Portal. Believers should use the GRACE AG mobile app."
        );
        return;
      }

      state.currentUserProfile = profile;
      state.churchId = profile.churchId || DEFAULT_CHURCH_ID;

      document.getElementById("sidebar-role-badge").textContent = profile.role.replace(/_/g, " ");
      document.getElementById("user-name").textContent = profile.displayName || firebaseUser.displayName || "Pastor";
      document.getElementById("user-email").textContent = profile.email || firebaseUser.email || "";
      document.getElementById("user-avatar").textContent = initials(profile.displayName || firebaseUser.email);
      document.getElementById("topbar-church-id").textContent = state.churchId;
      document
        .getElementById("super-admin-nav-group")
        .classList.toggle("hidden", profile.role !== "SUPER_ADMIN");

      authScreen.classList.add("hidden");
      appShell.classList.remove("hidden");
      subscribeChurchData();
      actions.navigate("overview");
    } catch (err) {
      console.error(err);
      showAuthError(friendlyErrorMessage(err, "Sign-in verification failed. Please try again."));
      await signOut(auth);
    }
  });
}

boot();
