import {
  createUserWithEmailAndPassword,
  getRedirectResult,
  onAuthStateChanged,
  signInWithEmailAndPassword,
  signInWithPopup,
  signInWithRedirect,
  signOut,
  updateProfile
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
  runTransaction,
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
  isInlineUploadedImage,
  normalizeAttachmentImageUrl,
  normalizeLogoUrl,
  randomId,
  resolvePhotoUrl,
  showToast
} from "./utils.js";
import { todayDateKey } from "./verses-catalog.js";
import {
  currentMonthKey,
  daysUntilMonthDay,
  dueDateForMonthKey,
  monthKeyToYm,
  monthYearFromKey,
  parseFlexibleMonthDay,
  renderAnnouncementsView,
  renderBirthdaysView,
  renderDailyVerseView,
  renderEventsView,
  renderFamiliesView,
  renderGivingView,
  renderMembersView,
  renderOverviewView,
  renderPrayersView,
  resolveSubMonthKey
} from "./views-pastor.js";
import {
  renderAuditLogsView,
  renderChurchAndPastorsView,
  renderUpdaterView
} from "./views-admin.js";
import {
  renderBelieverEventsView,
  renderBelieverGivingView,
  renderBelieverHomeView,
  renderBelieverOnboardingView,
  renderBelieverPrayerView,
  renderBelieverProfileView
} from "./views-believer.js";

const ROUTE_META = {
  "b-onboarding": { title: "Welcome to GRACE AG", subtitle: "Membership registration & status" },
  "b-home": { title: "GRACE AG", subtitle: "Daily verse, birthdays & church announcements" },
  "b-giving": { title: "Giving & Monthly Dues", subtitle: "Family subscription history & offerings" },
  "b-events": { title: "Events & Fellowship", subtitle: "Church services, sermons & care cells" },
  "b-prayer": { title: "Prayer & Pastoral Care", subtitle: "Submit confidential prayer requests & visits" },
  "b-profile": { title: "ID Card & Family", subtitle: "Digital membership card, profile & household" },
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
  sermons: [],
  fellowshipGroups: [],
  celebrations: [],
  auditLogs: [],
  believerMember: null,
  believerFamily: null,
  believerPrayers: [],
  believerSubscriptions: [],
  believerOfferings: [],
  ui: {
    lang: localStorage.getItem("grace_ag_lang") === "ta" ? "ta" : "en",
    authMode: "signin",
    believerEventsTab: "events",
    memberSearch: "",
    memberFilter: "ALL",
    givingTab: "subscriptions",
    givingMonth: currentMonthKey(),
    givingStatusFilter: "ALL",
    givingOffFilter: "ALL"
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

let pendingSignupDisplayName = "";
let explicitWebAuthAction = null; // "signup" | "signin" | "google" | null (page-load auto-restore)

async function forceLogoutDeletedWebAccount(firebaseUser, message) {
  clearListeners();
  state.currentUserProfile = null;
  state.believerMember = null;
  state.believerFamily = null;
  try {
    if (firebaseUser) await firebaseUser.delete();
  } catch {
    // Requires recent login; signOut below still forces full logout
  }
  try {
    await signOut(auth);
  } catch {
    // ignore
  }
  showAuthError(message || "Your account was removed by the church admin. Please sign up to create a new account.");
}

async function resolveOrClaimPortalProfile(firebaseUser, actionOrigin = null) {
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
      try {
        const inviteSnap = await getDoc(doc(db, "pastorInvites", `email_${emailLower}`));
        if (inviteSnap.exists()) {
          await updateDoc(userRef, {
            role: "PASTOR",
            accountStatus: "APPROVED",
            updatedAt: serverTimestamp()
          });
          return { ...data, role: "PASTOR", accountStatus: "APPROVED" };
        }
      } catch (inviteErr) {
        console.warn("Pastor invite check skipped:", inviteErr?.code || inviteErr?.message || inviteErr);
      }
    }
    return data;
  }

  // No /users/{uid} doc exists: check if this account was permanently deleted by Admin/Pastor
  let isDeletedTombstone = false;
  try {
    const deletedSnap = await getDoc(doc(db, "deletedAccounts", firebaseUser.uid));
    isDeletedTombstone = deletedSnap.exists();
  } catch {
    isDeletedTombstone = false;
  }

  if (emailLower !== BOOTSTRAP_SUPER_ADMIN_EMAIL) {
    if (isDeletedTombstone && actionOrigin !== "signup") {
      await forceLogoutDeletedWebAccount(
        firebaseUser,
        "Your account was deleted by the church admin. Please tap Create Account to sign up again."
      );
      return null;
    }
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
    try {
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
    } catch (inviteErr) {
      console.warn("Pastor invite check skipped during sign-up:", inviteErr?.code || inviteErr?.message || inviteErr);
    }
  }

  // Never auto-recreate a missing /users/{uid} on page-load restore or explicit Sign In!
  if (actionOrigin !== "signup" && actionOrigin !== "google") {
    await forceLogoutDeletedWebAccount(
      firebaseUser,
      actionOrigin === "signin"
        ? "No active account found for this login. If your account was removed, please tap Create Account to sign up."
        : "Your account was removed by the church admin. Please tap Create Account to sign up again."
    );
    return null;
  }

  if (isDeletedTombstone && actionOrigin === "signup") {
    try {
      await deleteDoc(doc(db, "deletedAccounts", firebaseUser.uid));
    } catch {
      // best effort
    }
  }

  // New Believer sign-up on iPhone / Web: create initial BELIEVER/PENDING profile cleanly
  const initialName =
    pendingSignupDisplayName ||
    firebaseUser.displayName ||
    (firebaseUser.email ? firebaseUser.email.split("@")[0] : "New Believer");
  pendingSignupDisplayName = "";
  const believerPayload = {
    uid: firebaseUser.uid,
    displayName: initialName,
    email: firebaseUser.email || "",
    phoneNumber: firebaseUser.phoneNumber || "",
    role: "BELIEVER",
    churchId: DEFAULT_CHURCH_ID,
    accountStatus: "PENDING",
    familyId: `fam_${firebaseUser.uid}`,
    photoUrl: firebaseUser.photoURL || "",
    profileCompleted: false,
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp()
  };
  await setDoc(userRef, believerPayload);
  return believerPayload;
}

function subscribeBelieverData() {
  clearListeners();
  const churchId = state.churchId;
  const uid = auth.currentUser?.uid;
  if (!uid) return;

  const rerenderIfSafe = () => {
    const activeEl = document.activeElement;
    const isEditingForm = activeEl && ["INPUT", "TEXTAREA", "SELECT"].includes(activeEl.tagName);
    const modalOpen = !document.getElementById("modal-root")?.classList.contains("hidden");
    if (!isEditingForm && !modalOpen) renderCurrentRoute();
  };

  const watch = (qOrRef, onNext, label) => {
    const unsub = onSnapshot(
      qOrRef,
      (snap) => {
        onNext(snap);
        rerenderIfSafe();
      },
      (err) => {
        console.warn(`Believer listener (${label}):`, err.message);
      }
    );
    unsubscribers.push(unsub);
  };

  // Watch own user doc live so Pastor approval unlocks dashboard AND admin deletion signs out immediately!
  watch(doc(db, "users", uid), (snap) => {
    if (!snap.exists()) {
      forceLogoutDeletedWebAccount(
        auth.currentUser,
        "Your account was deleted by the church admin. Please tap Create Account to sign up again."
      );
      return;
    }
    const prevStatus = state.currentUserProfile?.accountStatus;
    const prevRole = state.currentUserProfile?.role;
    const updated = { uid, ...snap.data() };
    state.currentUserProfile = updated;
    if (
      (prevStatus !== "APPROVED" && updated.accountStatus === "APPROVED") ||
      (prevRole === "BELIEVER" && (updated.role === "PASTOR" || updated.role === "SUPER_ADMIN"))
    ) {
      activateSessionShell(updated, auth.currentUser);
    }
  }, "selfUser");

  watch(doc(db, "churches", churchId), (snap) => {
    if (snap.exists()) {
      state.churchConfig = { churchId, ...snap.data() };
      const titleEl = document.getElementById("sidebar-church-name");
      if (titleEl && state.churchConfig.name) titleEl.textContent = state.churchConfig.name;
      applyChurchLogoToShell(state.churchConfig.logoUrl || "");
    }
  }, "churchConfig");

  watch(query(collection(db, "believers"), where("uid", "==", uid), limit(5)), (snap) => {
    const docs = snap.docs.map((d) => ({ memberId: d.id, ...d.data() }));
    if (docs.length === 0) {
      state.believerMember = null;
    } else {
      const primary = docs.find((d) => d.memberId === `mem_${uid}`) || docs[0];
      const mergedPhoto = resolvePhotoUrl(primary.profilePhotoUrl, ...docs.map((d) => d.profilePhotoUrl));
      state.believerMember = { ...primary, profilePhotoUrl: mergedPhoto };
    }
  }, "selfBeliever");

  if (state.currentUserProfile?.accountStatus !== "APPROVED") {
    return;
  }

  watch(doc(db, "dailyVerseConfig", churchId), (snap) => {
    state.dailyVerseConfig = snap.exists()
      ? { churchId, ...snap.data() }
      : { churchId, autoDailyEnabled: true, rotationHour: 6 };
  }, "dailyVerseConfig");

  watch(query(collection(db, "bibleVerses"), where("churchId", "==", churchId), limit(60)), (snap) => {
    state.verses = snap.docs
      .map((d) => ({ verseId: d.id, ...d.data() }))
      .sort((a, b) => (b.createdAt?.seconds || 0) - (a.createdAt?.seconds || 0));
  }, "bibleVerses");

  watch(query(collection(db, "announcements"), where("churchId", "==", churchId), limit(50)), (snap) => {
    state.announcements = snap.docs
      .map((d) => ({ announcementId: d.id, ...d.data() }))
      .sort((a, b) => (b.createdAtMillis || (b.createdAt?.seconds || 0) * 1000) - (a.createdAtMillis || (a.createdAt?.seconds || 0) * 1000));
  }, "announcements");

  watch(query(collection(db, "events"), where("churchId", "==", churchId), limit(60)), (snap) => {
    state.events = snap.docs
      .map((d) => ({ eventId: d.id, ...d.data() }))
      .sort((a, b) => (b.createdAtMillis || (b.updatedAt?.seconds || 0) * 1000) - (a.createdAtMillis || (a.updatedAt?.seconds || 0) * 1000));
  }, "events");

  watch(query(collection(db, "sermons"), where("churchId", "==", churchId), limit(50)), (snap) => {
    state.sermons = snap.docs
      .map((d) => ({ sermonId: d.id, ...d.data() }))
      .sort((a, b) => (b.createdAt?.seconds || 0) - (a.createdAt?.seconds || 0));
  }, "sermons");

  watch(query(collection(db, "fellowshipGroups"), where("churchId", "==", churchId), limit(50)), (snap) => {
    state.fellowshipGroups = snap.docs.map((d) => ({ groupId: d.id, ...d.data() }));
  }, "fellowshipGroups");

  watch(query(collection(db, "churchCelebrations"), where("churchId", "==", churchId), limit(250)), (snap) => {
    state.celebrations = snap.docs
      .map((d) => ({ celebrationId: d.id, ...d.data() }))
      .sort((a, b) => daysUntilMonthDay(a.monthDay) - daysUntilMonthDay(b.monthDay));
  }, "churchCelebrations");

  watch(query(collection(db, "prayerRequests"), where("uid", "==", uid), limit(50)), (snap) => {
    state.believerPrayers = snap.docs
      .map((d) => ({ requestId: d.id, ...d.data() }))
      .sort((a, b) => (b.createdAt?.seconds || 0) - (a.createdAt?.seconds || 0));
  }, "believerPrayers");

  watch(query(collection(db, "offerings"), where("uid", "==", uid), limit(100)), (snap) => {
    state.believerOfferings = snap.docs
      .map((d) => ({ transactionId: d.id, ...d.data() }))
      .sort((a, b) => (b.createdAt?.seconds || 0) - (a.createdAt?.seconds || 0));
  }, "believerOfferings");

  const effectiveFamId = state.currentUserProfile?.familyId || `fam_${uid}`;
  watch(doc(db, "families", effectiveFamId), (snap) => {
    if (snap.exists()) {
      state.believerFamily = { familyId: snap.id, ...snap.data() };
    }
  }, "believerFamily");

  const mergedSubsMap = new Map();
  const commitSubs = () => {
    state.believerSubscriptions = Array.from(mergedSubsMap.values()).sort((a, b) => {
      const cmp = resolveSubMonthKey(b).localeCompare(resolveSubMonthKey(a));
      return cmp !== 0 ? cmp : (b.updatedAt?.seconds || 0) - (a.updatedAt?.seconds || 0);
    });
  };
  watch(query(collection(db, "subscriptions"), where("familyId", "==", effectiveFamId), limit(60)), (snap) => {
    snap.docs.forEach((d) => mergedSubsMap.set(d.id, { subscriptionId: d.id, ...d.data() }));
    commitSubs();
  }, "believerSubsByFamily");
  watch(query(collection(db, "subscriptions"), where("uid", "==", uid), limit(60)), (snap) => {
    snap.docs.forEach((d) => mergedSubsMap.set(d.id, { subscriptionId: d.id, ...d.data() }));
    commitSubs();
  }, "believerSubsByUid");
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

  const selfUid = auth.currentUser?.uid;
  if (selfUid) {
    watch(doc(db, "users", selfUid), (snap) => {
      if (!snap.exists()) {
        forceLogoutDeletedWebAccount(
          auth.currentUser,
          "Your account was removed by the church admin. Please sign up to create a new account."
        );
      }
    }, "staffSelfUser");
  }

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

  watch(query(collection(db, "subscriptions"), where("churchId", "==", churchId), limit(500)), (snap) => {
    state.subscriptions = snap.docs
      .map((d) => ({ subscriptionId: d.id, ...d.data() }))
      .sort((a, b) => {
        const keyCmp = resolveSubMonthKey(b).localeCompare(resolveSubMonthKey(a));
        if (keyCmp !== 0) return keyCmp;
        return (b.updatedAt?.seconds || 0) - (a.updatedAt?.seconds || 0);
      });
  }, "subscriptions");

  watch(query(collection(db, "offerings"), where("churchId", "==", churchId), limit(250)), (snap) => {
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
    const role = state.currentUserProfile?.role;
    const isStaff = (role === "PASTOR" || role === "SUPER_ADMIN") && state.currentUserProfile?.accountStatus === "APPROVED";
    if (!isStaff && !route.startsWith("b-")) {
      route = state.currentUserProfile?.accountStatus === "APPROVED" ? "b-home" : "b-onboarding";
    }
    if (["updater", "church", "audit"].includes(route) && role !== "SUPER_ADMIN") {
      return;
    }
    state.route = route;
    document.querySelectorAll(".nav-item, .bottom-nav-item").forEach((el) => {
      el.classList.toggle("active", el.dataset.route === route);
    });
    const meta = ROUTE_META[route] || (isStaff ? ROUTE_META.overview : ROUTE_META["b-home"]);
    document.getElementById("page-title").textContent =
      route === "b-home" ? (state.churchConfig?.name || "GRACE AG") : meta.title;
    document.getElementById("page-subtitle").textContent = meta.subtitle;
    toggleMobileSidebar(false);
    window.scrollTo({ top: 0, behavior: "instant" });
    renderCurrentRoute();
  },

  rerender() {
    renderCurrentRoute();
  },

  toggleLanguage() {
    state.ui.lang = state.ui.lang === "ta" ? "en" : "ta";
    localStorage.setItem("grace_ag_lang", state.ui.lang);
    renderCurrentRoute();
  },

  async signOutNow() {
    clearListeners();
    await signOut(auth);
  },

  async refreshCurrentUser() {
    if (!auth.currentUser) return;
    try {
      const snap = await getDoc(doc(db, "users", auth.currentUser.uid));
      if (snap.exists()) {
        const updated = { uid: auth.currentUser.uid, ...snap.data() };
        state.currentUserProfile = updated;
        if (updated.accountStatus === "APPROVED") {
          showToast("Your membership is approved! Welcome to GRACE AG.", "success");
          activateSessionShell(updated, auth.currentUser);
        } else {
          showToast("Still awaiting Pastor review. Please check again shortly.", "info");
          renderCurrentRoute();
        }
      }
    } catch (err) {
      showToast(friendlyErrorMessage(err, "Could not refresh status."), "error");
    }
  },

  async submitBelieverRegistration({
    fullName,
    phoneNumber,
    email: emailInput = "",
    gender,
    dateOfBirth,
    occupation = "",
    address,
    pincode = "",
    maritalStatus = "SINGLE",
    spouseName = "",
    weddingAnniversary = "",
    childrenCount = 0,
    children = [],
    fatherName = "",
    motherName = "",
    parentsPhone = "",
    baptismStatus,
    baptismDate = "",
    baptismPlace = "",
    baptizedBy = "",
    holySpiritBaptized = false,
    acceptedChurchDoctrine = false,
    acceptedChurchDiscipline = false,
    committedToTitheOffering = false,
    committedToMonthlyDues = false,
    volunteeredGroups = [],
    familyName,
    profilePhotoUrl = ""
  }) {
    try {
      const uid = auth.currentUser?.uid;
      if (!uid) throw new Error("Please sign in first.");
      const cleanName = String(fullName || "").trim();
      const cleanPhone = String(phoneNumber || "").trim();
      const cleanPincode = String(pincode || "").replace(/\D/g, "").slice(0, 6);
      const cleanOccupation = String(occupation || "").trim();
      if (!cleanName || cleanPhone.replace(/\D/g, "").length < 10) {
        throw new Error("Full name and a valid 10-digit mobile number are required.");
      }
      if (!cleanOccupation) throw new Error("Please enter your occupation.");
      if (cleanPincode.length !== 6) throw new Error("Please enter a valid 6-digit pincode.");
      if (!acceptedChurchDoctrine || !acceptedChurchDiscipline || !committedToTitheOffering) {
        throw new Error("Please tick all required Church Doctrine and Tithe & Offering commitment boxes.");
      }
      const cleanMarital = String(maritalStatus || "SINGLE");
      const cleanSpouse = cleanMarital === "MARRIED" ? String(spouseName || "").trim() : "";
      if (cleanMarital === "MARRIED" && !cleanSpouse) {
        throw new Error("Please enter your spouse's full name.");
      }
      const cleanAnniversary = cleanMarital === "MARRIED" ? String(weddingAnniversary || "").trim() : "";
      const cleanChildren = cleanMarital === "SINGLE"
        ? []
        : (Array.isArray(children) ? children : [])
            .filter((c) => String(c?.name || "").trim())
            .map((c, idx) => ({
              id: String(c.id || `child_${idx + 1}`),
              name: String(c.name || "").trim(),
              gender: String(c.gender || "").trim(),
              dateOfBirth: String(c.dateOfBirth || "").trim()
            }));
      const effectiveChildrenCount = Math.max(Number(childrenCount || 0), cleanChildren.length);
      const cleanGroups = (Array.isArray(volunteeredGroups) ? volunteeredGroups : [])
        .map((g) => String(g || "").trim())
        .filter(Boolean);
      const resolvedPhoto = String(profilePhotoUrl || "").trim() || state.currentUserProfile?.photoUrl || "";

      const churchId = state.churchId || DEFAULT_CHURCH_ID;
      const familyId = state.currentUserProfile?.familyId || `fam_${uid}`;
      const memberId = `mem_${uid}`;
      const membershipId = state.currentUserProfile?.membershipId || `GAG-${new Date().getFullYear()}-${String(Math.floor(1000 + Math.random() * 9000))}`;
      const cleanFamilyName = String(familyName || "").trim() || `${cleanName} Family`;
      const email = String(emailInput || "").trim() || auth.currentUser?.email || state.currentUserProfile?.email || "";

      const dependentMembers = [];
      if (cleanSpouse) {
        dependentMembers.push({
          id: `spouse_${uid.slice(0, 6)}`,
          name: cleanSpouse,
          relationship: "Spouse",
          gender: String(gender || "").toLowerCase() === "male" ? "Female" : "Male",
          dateOfBirth: "",
          baptismStatus: "NOT_BAPTIZED",
          phoneNumber: "",
          linkedUid: "",
          membershipId: "",
          profilePhotoUrl: ""
        });
      }
      cleanChildren.forEach((child, idx) => {
        const gLower = child.gender.toLowerCase();
        dependentMembers.push({
          id: child.id || `child_${idx + 1}`,
          name: child.name,
          relationship: gLower === "male" ? "Son" : gLower === "female" ? "Daughter" : "Child",
          gender: child.gender,
          dateOfBirth: child.dateOfBirth,
          baptismStatus: "NOT_BAPTIZED",
          phoneNumber: "",
          linkedUid: "",
          membershipId: "",
          profilePhotoUrl: ""
        });
      });

      const sharedFields = {
        fullName: cleanName,
        phoneNumber: cleanPhone,
        email,
        gender: String(gender || "Male"),
        dateOfBirth: String(dateOfBirth || "").trim(),
        occupation: cleanOccupation,
        address: String(address || "").trim(),
        pincode: cleanPincode,
        maritalStatus: cleanMarital,
        weddingAnniversary: cleanAnniversary,
        spouseName: cleanSpouse,
        childrenCount: effectiveChildrenCount,
        children: cleanChildren,
        fatherName: String(fatherName || "").trim(),
        motherName: String(motherName || "").trim(),
        parentsPhone: String(parentsPhone || "").trim(),
        baptismStatus: String(baptismStatus || "NOT_BAPTIZED"),
        baptismDate: String(baptismDate || "").trim(),
        baptismPlace: String(baptismPlace || "").trim(),
        baptizedBy: String(baptizedBy || "").trim(),
        holySpiritBaptized: Boolean(holySpiritBaptized),
        acceptedChurchDoctrine: Boolean(acceptedChurchDoctrine),
        acceptedChurchDiscipline: Boolean(acceptedChurchDiscipline),
        committedToTitheOffering: Boolean(committedToTitheOffering),
        committedToMonthlyDues: Boolean(committedToMonthlyDues),
        volunteeredGroups: cleanGroups,
        ministryGroup: cleanGroups.join(", "),
        profilePhotoUrl: resolvedPhoto
      };

      await setDoc(doc(db, "believers", memberId), {
        memberId,
        uid,
        churchId,
        membershipId,
        ...sharedFields,
        familyId,
        familyName: cleanFamilyName,
        familyRole: "FAMILY_HEAD",
        familyMembers: dependentMembers,
        membershipStatus: "PENDING",
        verificationToken: `GAG-VERIFY-${membershipId}`,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp()
      }, { merge: true });

      await setDoc(doc(db, "membershipApplications", uid), {
        applicationId: uid,
        uid,
        churchId,
        ...sharedFields,
        familyId,
        familyName: cleanFamilyName,
        familyMembersCount: 1 + dependentMembers.length,
        familyMembers: dependentMembers,
        status: "PENDING",
        submittedAt: serverTimestamp()
      }, { merge: true });

      await setDoc(doc(db, "families", familyId), {
        familyId,
        churchId,
        familyName: cleanFamilyName,
        headUid: uid,
        headMemberId: memberId,
        headName: cleanName,
        headPhone: cleanPhone,
        address: cleanPincode ? `${String(address || "").trim()}, PIN: ${cleanPincode}` : String(address || "").trim(),
        dependentMembers,
        linkedMemberUids: [uid],
        sharedSubscriptionStatus: "PENDING",
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp()
      }, { merge: true });

      const userUpdate = {
        displayName: cleanName,
        phoneNumber: cleanPhone,
        membershipId,
        familyId,
        profileCompleted: true,
        updatedAt: serverTimestamp()
      };
      if (resolvedPhoto) userUpdate.photoUrl = resolvedPhoto;
      await updateDoc(doc(db, "users", uid), userUpdate);

      try {
        const parsedDob = parseFlexibleMonthDay(dateOfBirth);
        if (parsedDob) {
          await setDoc(doc(db, "churchCelebrations", `bday_${uid}`), {
            celebrationId: `bday_${uid}`,
            churchId,
            memberUid: uid,
            memberName: cleanName,
            profilePhotoUrl: resolvedPhoto,
            type: "BIRTHDAY",
            monthDay: parsedDob.monthDay,
            displayDate: parsedDob.displayDate,
            wishCount: 0,
            wishedByUids: [],
            recentWishes: [],
            updatedAt: serverTimestamp()
          }, { merge: true });
        }

        if (cleanMarital === "MARRIED" && cleanAnniversary) {
          const parsedAnniv = parseFlexibleMonthDay(cleanAnniversary);
          if (parsedAnniv) {
            await setDoc(doc(db, "churchCelebrations", `anniv_${uid}`), {
              celebrationId: `anniv_${uid}`,
              churchId,
              memberUid: uid,
              memberName: cleanSpouse ? `${cleanName} & ${cleanSpouse}` : cleanName,
              profilePhotoUrl: resolvedPhoto,
              type: "WEDDING_ANNIVERSARY",
              monthDay: parsedAnniv.monthDay,
              displayDate: parsedAnniv.displayDate,
              wishCount: 0,
              wishedByUids: [],
              recentWishes: [],
              updatedAt: serverTimestamp()
            }, { merge: true });
          }
        }
      } catch (celErr) {
        console.warn("Celebration sync skipped:", celErr?.code || celErr?.message || celErr);
      }

      state.currentUserProfile = {
        ...state.currentUserProfile,
        displayName: cleanName,
        phoneNumber: cleanPhone,
        membershipId,
        familyId,
        photoUrl: resolvedPhoto,
        profileCompleted: true
      };
      showToast("Registration submitted! Waiting for Pastor approval.", "success");
      renderCurrentRoute();
      return true;
    } catch (err) {
      showToast(friendlyErrorMessage(err, "Unable to submit registration. Please try again."), "error");
      return false;
    }
  },

  async sendBelieverCelebrationWish(cel) {
    try {
      const uid = auth.currentUser?.uid;
      if (!uid || !cel?.celebrationId) return;
      const existingUids = Array.isArray(cel.wishedByUids) ? cel.wishedByUids : [];
      if (existingUids.includes(uid)) return;
      const senderName = state.believerMember?.fullName || state.currentUserProfile?.displayName || "Church Member";
      const isAnniv = cel.type === "WEDDING_ANNIVERSARY";
      const wishMsg = isAnniv
        ? `Happy Wedding Anniversary ${cel.memberName}! May God bless your home.`
        : `Happy Birthday ${cel.memberName}! God bless you abundantly!`;
      const createdAtText = new Date().toLocaleString("en-IN", { day: "2-digit", month: "short", hour: "2-digit", minute: "2-digit" });
      const prevWishes = Array.isArray(cel.recentWishes) ? cel.recentWishes.slice(0, 49) : [];
      await updateDoc(doc(db, "churchCelebrations", cel.celebrationId), {
        wishCount: Number(cel.wishCount || existingUids.length) + 1,
        wishedByUids: [...existingUids, uid],
        recentWishes: [{ senderUid: uid, senderName, message: wishMsg, createdAtText }, ...prevWishes],
        updatedAt: serverTimestamp()
      });
      showToast(`Blessing sent to ${cel.memberName}!`, "success");
    } catch (err) {
      showToast(friendlyErrorMessage(err, "Could not send wish right now."), "error");
    }
  },

  async submitBelieverSubscriptionPayment({ existingSubscriptionId, monthKey, monthYear, amountDue, paymentMethod, transactionReference }) {
    try {
      const uid = auth.currentUser?.uid;
      if (!uid) throw new Error("Please sign in first.");
      const cleanRef = String(transactionReference || "").trim();
      if (!cleanRef) throw new Error("Please enter a UTR or payment reference.");
      const churchId = state.churchId || DEFAULT_CHURCH_ID;
      const familyId = state.believerFamily?.familyId || state.currentUserProfile?.familyId || `fam_${uid}`;
      const familyName = state.believerFamily?.familyName || state.believerMember?.familyName || `${state.currentUserProfile?.displayName || "Believer"} Family`;
      const memberCount = 1 + (Array.isArray(state.believerFamily?.dependentMembers) ? state.believerFamily.dependentMembers.length : 0);
      const payerName = state.believerMember?.fullName || state.currentUserProfile?.displayName || "Believer";
      const membershipId = state.believerMember?.membershipId || state.currentUserProfile?.membershipId || "";
      const subId = existingSubscriptionId || `sub_${familyId}_${monthKey}`;
      const todayLabel = new Date().toLocaleDateString("en-IN", { day: "2-digit", month: "short", year: "numeric" });
      const reqReceipt = `REQ-SUB-${monthKey.replace("_", "")}-${String(Math.floor(1000 + Math.random() * 9000))}`;

      const subRef = doc(db, "subscriptions", subId);
      const existingSnap = await getDoc(subRef);
      if (existingSnap.exists()) {
        await updateDoc(subRef, {
          status: "PENDING_VERIFICATION",
          amountPaid: 0,
          paidDate: todayLabel,
          paidByUid: uid,
          paidByName: payerName,
          paymentMethod,
          transactionReference: cleanRef,
          receiptNumber: reqReceipt,
          rejectionReason: "",
          updatedAt: serverTimestamp()
        });
      } else {
        await setDoc(subRef, {
          subscriptionId: subId,
          churchId,
          uid,
          familyId,
          familyName,
          familyMemberCount: memberCount,
          memberName: state.believerFamily?.headName || payerName,
          membershipId,
          monthKey,
          monthYear: monthYear || monthYearFromKey(monthKey),
          amountDue: Number(amountDue || state.churchConfig?.monthlyDuesAmount || 500),
          amountPaid: 0,
          status: "PENDING_VERIFICATION",
          dueDate: dueDateForMonthKey(monthKey),
          paidDate: todayLabel,
          paidByUid: uid,
          paidByName: payerName,
          paymentMethod,
          transactionReference: cleanRef,
          receiptNumber: reqReceipt,
          rejectionReason: "",
          updatedAt: serverTimestamp()
        });
      }

      if (monthKey === currentMonthKey() && state.believerFamily?.familyId) {
        try {
          await updateDoc(doc(db, "families", state.believerFamily.familyId), {
            sharedSubscriptionStatus: "PENDING_VERIFICATION",
            lastSubscriptionId: subId,
            lastPaidByUid: uid,
            lastPaidByName: payerName,
            updatedAt: serverTimestamp()
          });
        } catch { /* non-critical */ }
      }

      showToast("Monthly dues proof submitted for Pastor verification!", "success");
      return true;
    } catch (err) {
      showToast(friendlyErrorMessage(err, "Unable to submit payment proof. Please try again."), "error");
      return false;
    }
  },

  async submitBelieverOffering({ category, amount, paymentMethod, transactionReference, note }) {
    try {
      const uid = auth.currentUser?.uid;
      if (!uid) throw new Error("Please sign in first.");
      const numAmount = Number(amount || 0);
      if (!(numAmount > 0 && numAmount <= 10000000)) throw new Error("Enter a valid offering amount.");
      const cleanRef = String(transactionReference || "").trim();
      if (!cleanRef) throw new Error("Please enter a UTR or reference number.");
      const txId = randomId("off", 12);
      const payerName = state.believerMember?.fullName || state.currentUserProfile?.displayName || "Believer";
      const membershipId = state.believerMember?.membershipId || state.currentUserProfile?.membershipId || "";
      const catCode = String(category || "OFFR").slice(0, 4).toUpperCase();
      const receiptNumber = `REQ-${catCode}-${String(Math.floor(100000 + Math.random() * 900000))}`;
      const todayLabel = new Date().toLocaleDateString("en-IN", { day: "2-digit", month: "short", year: "numeric" });

      await setDoc(doc(db, "offerings", txId), {
        transactionId: txId,
        uid,
        churchId: state.churchId || DEFAULT_CHURCH_ID,
        donorName: payerName,
        membershipId,
        category,
        amount: numAmount,
        paymentMethod,
        status: "PENDING",
        date: todayLabel,
        note: String(note || "").trim(),
        transactionReference: cleanRef,
        receiptNumber,
        createdAt: serverTimestamp()
      });
      showToast("Offering submitted! Pastor will verify and issue official receipt.", "success");
      return true;
    } catch (err) {
      showToast(friendlyErrorMessage(err, "Unable to submit offering right now."), "error");
      return false;
    }
  },

  async toggleBelieverEventRsvp(ev) {
    try {
      const uid = auth.currentUser?.uid;
      if (!uid || !ev?.eventId) return;
      const current = Array.isArray(ev.attendeeIds) ? ev.attendeeIds : [];
      const isGoing = current.includes(uid);
      const next = isGoing ? current.filter((id) => id !== uid) : [...current, uid];
      await updateDoc(doc(db, "events", ev.eventId), {
        attendeeIds: next,
        registeredCount: next.length,
        updatedAt: serverTimestamp()
      });
      showToast(isGoing ? "RSVP cancelled." : "RSVP confirmed! See you there.", "success");
    } catch (err) {
      showToast(friendlyErrorMessage(err, "Could not update RSVP."), "error");
    }
  },

  async submitBelieverPrayer({ title, description, privacy, isAnonymous }) {
    try {
      const uid = auth.currentUser?.uid;
      if (!uid) throw new Error("Please sign in first.");
      const cleanTitle = String(title || "").trim();
      const cleanDesc = String(description || "").trim();
      if (!cleanTitle || !cleanDesc) throw new Error("Please enter both title and details.");
      const requestId = randomId("pr", 12);
      const senderName = isAnonymous
        ? "Anonymous Believer"
        : (state.believerMember?.fullName || state.currentUserProfile?.displayName || "Believer");
      const todayLabel = new Date().toLocaleDateString("en-IN", { day: "2-digit", month: "short", year: "numeric" });

      await setDoc(doc(db, "prayerRequests", requestId), {
        requestId,
        uid,
        churchId: state.churchId || DEFAULT_CHURCH_ID,
        requesterName: senderName,
        title: cleanTitle.slice(0, 195),
        description: cleanDesc.slice(0, 1950),
        privacy: ["PASTOR_ONLY", "PRAYER_INTERCESSORS", "CHURCH_FAMILY"].includes(privacy) ? privacy : "PASTOR_ONLY",
        isAnonymous: Boolean(isAnonymous),
        status: "NEW",
        submittedDate: todayLabel,
        pastorResponse: "",
        createdAt: serverTimestamp()
      });
      showToast("Prayer request sent to your Pastor.", "success");
      return true;
    } catch (err) {
      showToast(friendlyErrorMessage(err, "Could not submit prayer request."), "error");
      return false;
    }
  },

  async requestPastoralVisit({ careType, locationDetails, notes }) {
    try {
      const uid = auth.currentUser?.uid;
      if (!uid) throw new Error("Please sign in first.");
      const alertId = randomId("care", 12);
      const name = state.believerMember?.fullName || state.currentUserProfile?.displayName || "Believer";
      await setDoc(doc(db, "pastoralCareAlerts", alertId), {
        alertId,
        churchId: state.churchId || DEFAULT_CHURCH_ID,
        memberUid: uid,
        memberName: name,
        memberPhone: state.believerMember?.phoneNumber || state.currentUserProfile?.phoneNumber || "",
        membershipId: state.believerMember?.membershipId || state.currentUserProfile?.membershipId || "",
        careType: ["HOSPITAL_VISIT", "HOME_BLESSING", "BEREAVEMENT_CARE"].includes(careType) ? careType : "HOME_BLESSING",
        status: "PENDING",
        locationDetails: String(locationDetails || "").trim(),
        notes: String(notes || "").trim(),
        createdAt: serverTimestamp()
      });
      showToast("Pastoral visit request sent!", "success");
      return true;
    } catch (err) {
      showToast(friendlyErrorMessage(err, "Could not send visit request."), "error");
      return false;
    }
  },

  async updateBelieverProfile({
    fullName,
    phoneNumber,
    email = "",
    gender = "",
    dateOfBirth = "",
    occupation = "",
    address = "",
    pincode = "",
    maritalStatus = "SINGLE",
    spouseName = "",
    weddingAnniversary = "",
    childrenCount = 0,
    children = [],
    fatherName = "",
    motherName = "",
    parentsPhone = "",
    baptismStatus = "NOT_BAPTIZED",
    baptismDate = "",
    baptismPlace = "",
    baptizedBy = "",
    holySpiritBaptized = false,
    volunteeredGroups = [],
    ministryGroup = "",
    acceptedChurchDoctrine = false,
    acceptedChurchDiscipline = false,
    committedToTitheOffering = false,
    committedToMonthlyDues = false,
    profilePhotoUrl = null
  }) {
    try {
      const uid = auth.currentUser?.uid;
      if (!uid) throw new Error("Please sign in first.");
      const cleanName = String(fullName || "").trim();
      const cleanPhone = String(phoneNumber || "").trim();
      const cleanEmail = String(email || "").trim();
      const cleanPincode = String(pincode || "").replace(/\D/g, "").slice(0, 6);
      if (!cleanName) throw new Error("Name cannot be empty.");
      if (cleanPincode && cleanPincode.length !== 6) {
        throw new Error("Please enter a valid 6-digit pincode.");
      }

      const cleanMarital = String(maritalStatus || "SINGLE").toUpperCase();
      const cleanSpouse = cleanMarital === "MARRIED" ? String(spouseName || "").trim() : "";
      if (cleanMarital === "MARRIED" && !cleanSpouse) {
        throw new Error("Please enter your spouse's full name.");
      }
      const cleanAnniversary = cleanMarital === "MARRIED" ? String(weddingAnniversary || "").trim() : "";
      const safeChildrenCount = cleanMarital === "SINGLE" ? 0 : Math.min(10, Math.max(0, Number(childrenCount || 0)));
      const cleanChildren = cleanMarital === "SINGLE"
        ? []
        : (Array.isArray(children) ? children : [])
            .slice(0, safeChildrenCount)
            .map((c, idx) => ({
              id: String(c?.id || `child_${idx + 1}`),
              name: String(c?.name || "").trim(),
              gender: String(c?.gender || "").trim(),
              dateOfBirth: String(c?.dateOfBirth || "").trim()
            }));
      if (cleanChildren.some((c) => !c.name)) {
        throw new Error("Please enter the full name for each child listed.");
      }

      const cleanGroups = (Array.isArray(volunteeredGroups) ? volunteeredGroups : [])
        .map((g) => String(g || "").trim())
        .filter(Boolean);
      const cleanMinistry = String(ministryGroup || "").trim() || cleanGroups.join(", ");
      const cleanBaptismStatus = String(baptismStatus || "NOT_BAPTIZED");
      const churchId = state.churchId || DEFAULT_CHURCH_ID;
      const existingMember = state.believerMember || {};
      const docId = existingMember.memberId || `mem_${uid}`;
      const membershipId = existingMember.membershipId || state.currentUserProfile?.membershipId || "";
      const resolvedPhoto = (profilePhotoUrl && profilePhotoUrl.length <= 195000)
        ? profilePhotoUrl
        : (existingMember.profilePhotoUrl || state.currentUserProfile?.photoUrl || "");

      const userPatch = {
        displayName: cleanName,
        phoneNumber: cleanPhone,
        profileCompleted: true,
        updatedAt: serverTimestamp()
      };
      if (cleanEmail) userPatch.email = cleanEmail;
      if (profilePhotoUrl && profilePhotoUrl.length <= 195000) {
        userPatch.photoUrl = profilePhotoUrl;
      }
      await updateDoc(doc(db, "users", uid), userPatch);

      const believerPatch = {
        memberId: docId,
        uid,
        churchId,
        membershipId,
        fullName: cleanName,
        phoneNumber: cleanPhone,
        email: cleanEmail,
        gender: String(gender || "").trim(),
        dateOfBirth: String(dateOfBirth || "").trim(),
        occupation: String(occupation || "").trim(),
        address: String(address || "").trim(),
        pincode: cleanPincode,
        maritalStatus: cleanMarital,
        spouseName: cleanSpouse,
        weddingAnniversary: cleanAnniversary,
        childrenCount: cleanChildren.length,
        children: cleanChildren,
        fatherName: String(fatherName || "").trim(),
        motherName: String(motherName || "").trim(),
        parentsPhone: String(parentsPhone || "").trim(),
        baptismStatus: cleanBaptismStatus,
        baptismDate: cleanBaptismStatus === "BAPTIZED" ? String(baptismDate || "").trim() : "",
        baptismPlace: cleanBaptismStatus === "BAPTIZED" ? String(baptismPlace || "").trim() : "",
        baptizedBy: cleanBaptismStatus === "BAPTIZED" ? String(baptizedBy || "").trim() : "",
        holySpiritBaptized: Boolean(holySpiritBaptized),
        volunteeredGroups: cleanGroups,
        ministryGroup: cleanMinistry,
        acceptedChurchDoctrine: Boolean(acceptedChurchDoctrine),
        acceptedChurchDiscipline: Boolean(acceptedChurchDiscipline),
        committedToTitheOffering: Boolean(committedToTitheOffering),
        committedToMonthlyDues: Boolean(committedToMonthlyDues),
        updatedAt: serverTimestamp()
      };
      if (resolvedPhoto && resolvedPhoto.length <= 195000) {
        believerPatch.profilePhotoUrl = resolvedPhoto;
      }
      await setDoc(doc(db, "believers", docId), believerPatch, { merge: true });
      if (docId !== `mem_${uid}`) {
        await setDoc(doc(db, "believers", `mem_${uid}`), { ...believerPatch, memberId: `mem_${uid}` }, { merge: true }).catch(() => {});
      }

      // Sync memberLookup keys
      const lookupPayload = {
        uid,
        memberId: docId,
        membershipId,
        churchId,
        fullName: cleanName,
        phoneNumber: cleanPhone,
        baptismStatus: cleanBaptismStatus,
        gender: String(gender || "").trim(),
        dateOfBirth: String(dateOfBirth || "").trim(),
        profilePhotoUrl: resolvedPhoto && resolvedPhoto.length <= 195000 ? resolvedPhoto : "",
        updatedAt: serverTimestamp()
      };
      const cleanIdKey = String(membershipId || "").trim().toUpperCase();
      if (cleanIdKey && cleanIdKey !== "PENDING ID") {
        await setDoc(doc(db, "memberLookup", `id_${cleanIdKey}`), lookupPayload, { merge: true }).catch(() => {});
      }
      const phoneDigits = cleanPhone.replace(/\D/g, "");
      if (phoneDigits.length >= 10) {
        await setDoc(doc(db, "memberLookup", `phone_${phoneDigits.slice(-10)}`), lookupPayload, { merge: true }).catch(() => {});
      }

      // Sync Birthday & Wedding Anniversary celebrations
      const parsedDob = parseFlexibleMonthDay(dateOfBirth);
      if (parsedDob) {
        await setDoc(doc(db, "churchCelebrations", `bday_${uid}`), {
          celebrationId: `bday_${uid}`,
          churchId,
          memberUid: uid,
          memberName: cleanName,
          profilePhotoUrl: resolvedPhoto,
          type: "BIRTHDAY",
          monthDay: parsedDob.monthDay,
          displayDate: parsedDob.displayDate,
          updatedAt: serverTimestamp()
        }, { merge: true }).catch(() => {});
      }
      const parsedAnniv = cleanMarital === "MARRIED" ? parseFlexibleMonthDay(cleanAnniversary) : null;
      if (parsedAnniv) {
        await setDoc(doc(db, "churchCelebrations", `anniv_${uid}`), {
          celebrationId: `anniv_${uid}`,
          churchId,
          memberUid: uid,
          memberName: cleanSpouse ? `${cleanName} & ${cleanSpouse}` : cleanName,
          profilePhotoUrl: resolvedPhoto,
          type: "WEDDING_ANNIVERSARY",
          monthDay: parsedAnniv.monthDay,
          displayDate: parsedAnniv.displayDate,
          updatedAt: serverTimestamp()
        }, { merge: true }).catch(() => {});
      }

      showToast("Full profile updated successfully!", "success");
      return true;
    } catch (err) {
      showToast(friendlyErrorMessage(err, "Could not update profile."), "error");
      return false;
    }
  },

  async addBelieverFamilyDependent({ name, relationship, baptismStatus }) {
    try {
      const uid = auth.currentUser?.uid;
      if (!uid) throw new Error("Please sign in first.");
      const cleanName = String(name || "").trim();
      if (!cleanName) throw new Error("Please enter member's name.");
      const churchId = state.churchId || DEFAULT_CHURCH_ID;
      const famId = state.believerFamily?.familyId || state.currentUserProfile?.familyId || `fam_${uid}`;
      const existingDeps = Array.isArray(state.believerFamily?.dependentMembers) ? state.believerFamily.dependentMembers : [];
      const newEntry = {
        id: randomId("dep", 8),
        name: cleanName,
        relationship: String(relationship || "Other"),
        baptismStatus: String(baptismStatus || "NOT_BAPTIZED")
      };

      if (state.believerFamily?.familyId) {
        await updateDoc(doc(db, "families", famId), {
          dependentMembers: [...existingDeps, newEntry],
          updatedAt: serverTimestamp()
        });
      } else {
        const myName = state.believerMember?.fullName || state.currentUserProfile?.displayName || "Believer";
        await setDoc(doc(db, "families", famId), {
          familyId: famId,
          churchId,
          familyName: `${myName} Family`,
          headUid: uid,
          headMemberId: `mem_${uid}`,
          headName: myName,
          headPhone: state.believerMember?.phoneNumber || state.currentUserProfile?.phoneNumber || "",
          dependentMembers: [newEntry],
          linkedMemberUids: [uid],
          sharedSubscriptionStatus: "PENDING",
          createdAt: serverTimestamp(),
          updatedAt: serverTimestamp()
        });
      }
      showToast(`${cleanName} added to your church family!`, "success");
      return true;
    } catch (err) {
      showToast(friendlyErrorMessage(err, "Could not add family member."), "error");
      return false;
    }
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

      // 8. Record deleted account tombstone so the user's cached session is forced to sign out immediately
      try {
        await setDoc(doc(db, "deletedAccounts", uid), {
          uid,
          churchId: state.churchId,
          deletedByUid: actorUid || "",
          deletedByName: state.currentUserProfile?.displayName || "Admin",
          deletedAt: serverTimestamp()
        });
      } catch {
        // best-effort tombstone
      }

      // 9. Primary user document deletion (authoritative)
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

  async publishAnnouncement({ category, titleEnglish, titleTamil, bodyEnglish, bodyTamil, imageUrl = "" }) {
    try {
      const announcementId = randomId("ann", 8);
      const titleEn = String(titleEnglish || "").trim();
      const bodyEn = String(bodyEnglish || "").trim();
      const imgCheck = normalizeAttachmentImageUrl(imageUrl);
      if (!imgCheck.ok) throw new Error(imgCheck.error);
      const safeCat = category || "GENERAL_NOTICE";
      const todayLabel = new Date().toLocaleDateString("en-IN", { day: "2-digit", month: "short", year: "numeric" });
      await setDoc(doc(db, "announcements", announcementId), {
        announcementId,
        churchId: state.churchId,
        titleEnglish: titleEn,
        titleTamil: String(titleTamil || "").trim() || titleEn,
        bodyEnglish: bodyEn,
        bodyTamil: String(bodyTamil || "").trim() || bodyEn,
        category: safeCat,
        publishDate: todayLabel,
        expiryDate: "",
        isEmergency: safeCat === "EMERGENCY_NOTICE",
        authorName: state.currentUserProfile?.displayName || "Pastor",
        targetGroup: "ALL",
        imageUrl: imgCheck.url || "",
        createdAtMillis: Date.now(),
        createdBy: auth.currentUser.uid,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp()
      });
      await recordAuditLog(`Web Portal: Published announcement "${titleEn}"`);
      showToast("Announcement broadcast to all members!", "success");
      return true;
    } catch (err) {
      showToast(friendlyErrorMessage(err, "Failed to publish announcement. Please try again."), "error");
      return false;
    }
  },

  async removeAnnouncementImage(announcementId) {
    try {
      await updateDoc(doc(db, "announcements", announcementId), {
        imageUrl: "",
        updatedAt: serverTimestamp()
      });
      await recordAuditLog(`Web Portal: Removed image from announcement ${announcementId}`);
      showToast("Announcement image removed to free storage.", "success");
    } catch (err) {
      showToast(friendlyErrorMessage(err, "Failed to remove announcement image."), "error");
    }
  },

  async cleanupAnnouncementImages(olderThanDays = 30) {
    try {
      const cutoff = Date.now() - olderThanDays * 24 * 60 * 60 * 1000;
      const targets = state.announcements.filter((a) => {
        if (!isInlineUploadedImage(a.imageUrl)) return false;
        if (olderThanDays <= 0) return true;
        const ms = Number(a.createdAtMillis || 0) || (a.createdAt?.toDate ? a.createdAt.toDate().getTime() : 0);
        return ms <= 0 || ms < cutoff;
      });
      for (const a of targets) {
        await updateDoc(doc(db, "announcements", a.announcementId), {
          imageUrl: "",
          updatedAt: serverTimestamp()
        });
      }
      await recordAuditLog(`Web Portal: Cleaned up ${targets.length} announcement image(s)`);
      showToast(targets.length > 0 ? `Cleared ${targets.length} announcement image(s).` : "No matching images to clean up.", "success");
    } catch (err) {
      showToast(friendlyErrorMessage(err, "Failed to clean up announcement images."), "error");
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

  async _nextSequentialReceipt(counterKey, prefix) {
    try {
      const counterRef = doc(db, "churches", state.churchId, "counters", counterKey);
      const seq = await runTransaction(db, async (tx) => {
        const snap = await tx.get(counterRef);
        const current = snap.exists() ? Number(snap.data()?.lastNumber || 0) : 0;
        const next = current + 1;
        tx.set(counterRef, { lastNumber: next });
        return next;
      });
      return `${prefix}-${String(seq).padStart(4, "0")}`;
    } catch {
      return `${prefix}-${Date.now().toString().slice(-4)}`;
    }
  },

  async verifySubscription(subscriptionId, approve, rejectionReason = "") {
    try {
      const sub = state.subscriptions.find((s) => s.subscriptionId === subscriptionId);
      if (!sub) return;
      const curKey = currentMonthKey();
      const resolvedKey = resolveSubMonthKey(sub) || curKey;
      const monthYm = monthKeyToYm(resolvedKey);
      const monthYear = sub.monthYear || monthYearFromKey(resolvedKey);
      const todayLabel = new Date().toLocaleDateString("en-IN", { day: "2-digit", month: "short", year: "numeric" });
      const updatesCurrentCycle = !resolvedKey || resolvedKey >= curKey;

      if (approve) {
        const existingRec = String(sub.receiptNumber || "");
        const receipt = existingRec.startsWith("REC-")
          ? existingRec
          : await actions._nextSequentialReceipt(`receipt_sub_${monthYm}`, `REC-SUB-${monthYm}`);
        await updateDoc(doc(db, "subscriptions", subscriptionId), {
          status: "PAID",
          monthKey: resolvedKey,
          monthYear,
          amountPaid: Number(sub.amountDue || 0),
          paidDate: sub.paidDate || todayLabel,
          paymentMethod: sub.paymentMethod || "CASH_OFFLINE",
          receiptNumber: receipt,
          rejectionReason: "",
          updatedAt: serverTimestamp()
        });
        if (sub.familyId && updatesCurrentCycle) {
          await setDoc(
            doc(db, "families", sub.familyId),
            {
              sharedSubscriptionStatus: "PAID",
              lastSubscriptionId: subscriptionId,
              lastPaidDate: sub.paidDate || todayLabel,
              lastPaidMonthYear: monthYear,
              lastPaidByUid: sub.paidByUid || "",
              lastPaidByName: sub.paidByName || "",
              updatedAt: serverTimestamp()
            },
            { merge: true }
          );
        }
        await recordAuditLog(`Web Portal: Verified monthly dues PAID for ${sub.familyName || sub.memberName} (${monthYear})`);
        showToast(`Monthly family subscription (${monthYear}) marked PAID!`, "success");
      } else {
        const cleanReason =
          String(rejectionReason || "").trim().slice(0, 240) ||
          "Payment reference could not be verified. Please verify details and resubmit.";
        await updateDoc(doc(db, "subscriptions", subscriptionId), {
          status: "PENDING",
          monthKey: resolvedKey,
          monthYear,
          amountPaid: 0,
          paidDate: "",
          paidByUid: "",
          paidByName: "",
          paymentMethod: "",
          transactionReference: "",
          receiptNumber: "",
          rejectionReason: cleanReason,
          updatedAt: serverTimestamp()
        });
        if (sub.familyId && updatesCurrentCycle) {
          await setDoc(
            doc(db, "families", sub.familyId),
            { sharedSubscriptionStatus: "PENDING", updatedAt: serverTimestamp() },
            { merge: true }
          );
        }
        await recordAuditLog(`Web Portal: Rejected dues claim for ${sub.familyName || sub.memberName} (${monthYear}): ${cleanReason}`);
        showToast("Payment claim returned to PENDING with reason.", "info");
      }
    } catch (err) {
      showToast(friendlyErrorMessage(err, "Verification failed. Please try again."), "error");
    }
  },

  async waiveSubscription(subscriptionId, note = "") {
    try {
      const sub = state.subscriptions.find((s) => s.subscriptionId === subscriptionId);
      if (!sub) return;
      const curKey = currentMonthKey();
      const resolvedKey = resolveSubMonthKey(sub) || curKey;
      const monthYear = sub.monthYear || monthYearFromKey(resolvedKey);
      const todayLabel = new Date().toLocaleDateString("en-IN", { day: "2-digit", month: "short", year: "numeric" });
      await updateDoc(doc(db, "subscriptions", subscriptionId), {
        status: "WAIVED",
        monthKey: resolvedKey,
        monthYear,
        amountPaid: 0,
        paidDate: todayLabel,
        paymentMethod: "WAIVED",
        transactionReference: String(note || "").trim().slice(0, 120),
        rejectionReason: "",
        updatedAt: serverTimestamp()
      });
      if (sub.familyId && (!resolvedKey || resolvedKey >= curKey)) {
        await setDoc(
          doc(db, "families", sub.familyId),
          {
            sharedSubscriptionStatus: "WAIVED",
            lastSubscriptionId: subscriptionId,
            lastPaidDate: todayLabel,
            lastPaidMonthYear: monthYear,
            updatedAt: serverTimestamp()
          },
          { merge: true }
        );
      }
      await recordAuditLog(`Web Portal: Waived ${monthYear} dues for ${sub.familyName || sub.memberName}`);
      showToast(`Monthly due waived for ${sub.familyName || sub.memberName}.`, "success");
    } catch (err) {
      showToast(friendlyErrorMessage(err, "Could not waive subscription. Please try again."), "error");
    }
  },

  async generateFamilyDues(monthKeyInput) {
    try {
      const curKey = currentMonthKey();
      const targetKey =
        monthKeyInput && monthKeyInput !== "ALL" && /^\d{4}_\d{2}$/.test(monthKeyInput)
          ? monthKeyInput
          : curKey;
      const targetLabel = monthYearFromKey(targetKey);
      const dueDate = dueDateForMonthKey(targetKey);
      const rawDues = Number(state.churchConfig?.monthlyDuesAmount ?? 500);
      const amountDue = Number.isFinite(rawDues) ? Math.max(0, Math.min(1000000, rawDues)) : 500;
      const initialStatus = amountDue <= 0 ? "WAIVED" : "PENDING";

      const userByUid = new Map((state.users || []).map((u) => [u.uid, u]));
      const believerByUid = new Map((state.believers || []).map((b) => [b.uid, b]));
      const households = new Map();

      for (const fam of state.families || []) {
        if (!fam.familyId) continue;
        const headUser = fam.headUid ? userByUid.get(fam.headUid) : null;
        if (headUser && (headUser.accountStatus === "REJECTED" || headUser.accountStatus === "SUSPENDED")) {
          const hasOtherActive = (fam.linkedMemberUids || []).some((uid) => {
            const u = userByUid.get(uid);
            return u && u.accountStatus !== "REJECTED" && u.accountStatus !== "SUSPENDED";
          });
          if (!hasOtherActive) continue;
        }
        const linked = Array.isArray(fam.linkedMemberUids) ? fam.linkedMemberUids : [];
        const deps = (Array.isArray(fam.dependentMembers) ? fam.dependentMembers : []).filter(
          (d) => !d.linkedUid || d.linkedUid !== fam.headUid
        );
        const memberCount = Math.max(1 + deps.length, linked.length, 1);
        const headBeliever = fam.headUid ? believerByUid.get(fam.headUid) : null;
        households.set(fam.familyId, {
          familyId: fam.familyId,
          uid: fam.headUid || linked[0] || "",
          familyName: fam.familyName || `${fam.headName || headUser?.displayName || "Household"} Family`,
          memberName: fam.headName || headUser?.displayName || "Household Head",
          membershipId: fam.headMemberId || headUser?.membershipId || headBeliever?.membershipId || "",
          familyMemberCount: memberCount
        });
      }

      for (const b of state.believers || []) {
        if (!b.uid) continue;
        if (b.membershipStatus === "REJECTED" || b.membershipStatus === "SUSPENDED") continue;
        const famId = b.familyId || `fam_${b.uid}`;
        if (households.has(famId)) continue;
        const alreadyInOther = Array.from(state.families || []).some(
          (f) => f.headUid === b.uid || (Array.isArray(f.linkedMemberUids) && f.linkedMemberUids.includes(b.uid))
        );
        if (alreadyInOther) continue;
        households.set(famId, {
          familyId: famId,
          uid: b.uid,
          familyName: b.familyName || `${b.fullName || "Believer"} Family`,
          memberName: b.fullName || "Believer",
          membershipId: b.membershipId || "",
          familyMemberCount: Math.max(1, 1 + (Array.isArray(b.familyMembers) ? b.familyMembers.length : 0))
        });
      }

      let createdCount = 0;
      for (const hh of households.values()) {
        if (!hh.uid) continue;
        const safeFam = String(hh.familyId).replace(/[^A-Za-z0-9_-]/g, "_");
        const subId = `sub_${safeFam}_${targetKey}`;
        const subRef = doc(db, "subscriptions", subId);
        const existingSnap = await getDoc(subRef);
        if (existingSnap.exists()) continue;

        await setDoc(subRef, {
          subscriptionId: subId,
          churchId: state.churchId,
          uid: hh.uid,
          familyId: hh.familyId,
          familyName: hh.familyName,
          familyMemberCount: hh.familyMemberCount,
          memberName: hh.memberName,
          membershipId: hh.membershipId,
          monthKey: targetKey,
          monthYear: targetLabel,
          amountDue,
          amountPaid: 0,
          status: initialStatus,
          dueDate,
          paidDate: "",
          paidByUid: "",
          paidByName: "",
          paymentMethod: "",
          transactionReference: "",
          receiptNumber: "",
          rejectionReason: "",
          updatedAt: serverTimestamp()
        });

        if (targetKey >= curKey) {
          try {
            await setDoc(
              doc(db, "families", hh.familyId),
              {
                sharedSubscriptionStatus: initialStatus,
                lastSubscriptionId: subId,
                updatedAt: serverTimestamp()
              },
              { merge: true }
            );
          } catch { /* ignore non-existent solo family */ }
        }
        createdCount += 1;
      }

      await recordAuditLog(`Web Portal: Generated ${createdCount} household bill(s) for ${targetLabel}`);
      showToast(
        createdCount > 0
          ? `Generated ${createdCount} family monthly due(s) for ${targetLabel}!`
          : `All active households already have a bill for ${targetLabel}.`,
        createdCount > 0 ? "success" : "info"
      );
    } catch (err) {
      showToast(friendlyErrorMessage(err, "Unable to generate monthly dues. Please try again."), "error");
    }
  },

  async verifyOffering(transactionId, nextStatus) {
    try {
      const off = state.offerings.find((o) => o.transactionId === transactionId);
      if (!off) return;
      let receipt = String(off.receiptNumber || "");
      if (nextStatus === "SUCCESS" && !receipt.startsWith("REC-")) {
        const catCodes = {
          TITHE: "TITH",
          GENERAL_OFFERING: "GEN",
          MISSIONARY_SUPPORT: "MISS",
          BUILDING_FUND: "BLDG",
          CHARITY_WELFARE: "CHAR",
          SPECIAL_THANKSGIVING: "THNK"
        };
        const code = catCodes[off.category] || "OFF";
        const ym = monthKeyToYm(currentMonthKey());
        receipt = await actions._nextSequentialReceipt(`receipt_off_${ym}`, `REC-${code}-${ym}`);
      }
      await updateDoc(doc(db, "offerings", transactionId), {
        status: nextStatus,
        receiptNumber: receipt || `REQ-OFF-${Date.now().toString().slice(-4)}`,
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
      const imgCheck = normalizeAttachmentImageUrl(payload.imageUrl || "");
      if (!imgCheck.ok) throw new Error(imgCheck.error);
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
        isRsvpRequired: true,
        capacity: Math.max(1, Math.min(10000, Math.round(Number(payload.capacity || 300)))),
        registeredCount: 0,
        attendeeIds: [],
        organizer: state.currentUserProfile?.displayName || "Church Leadership",
        category: payload.category || "SUNDAY_SERVICE",
        imageUrl: imgCheck.url || "",
        createdAtMillis: Date.now(),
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

  async removeEventImage(eventId) {
    try {
      await updateDoc(doc(db, "events", eventId), {
        imageUrl: "",
        updatedAt: serverTimestamp()
      });
      await recordAuditLog(`Web Portal: Removed image from event ${eventId}`);
      showToast("Event image removed to free storage.", "success");
    } catch (err) {
      showToast(friendlyErrorMessage(err, "Failed to remove event image."), "error");
    }
  },

  async cleanupEventImages(olderThanDays = 30) {
    try {
      const cutoff = Date.now() - olderThanDays * 24 * 60 * 60 * 1000;
      const targets = state.events.filter((ev) => {
        if (!isInlineUploadedImage(ev.imageUrl)) return false;
        if (olderThanDays <= 0) return true;
        const ms = Number(ev.createdAtMillis || 0) || (ev.createdAt?.toDate ? ev.createdAt.toDate().getTime() : 0);
        return ms <= 0 || ms < cutoff;
      });
      for (const ev of targets) {
        await updateDoc(doc(db, "events", ev.eventId), {
          imageUrl: "",
          updatedAt: serverTimestamp()
        });
      }
      await recordAuditLog(`Web Portal: Cleaned up ${targets.length} event image(s)`);
      showToast(targets.length > 0 ? `Cleared ${targets.length} event image(s).` : "No matching images to clean up.", "success");
    } catch (err) {
      showToast(friendlyErrorMessage(err, "Failed to clean up event images."), "error");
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
    case "b-onboarding": return renderBelieverOnboardingView(container, state, actions);
    case "b-home": return renderBelieverHomeView(container, state, actions);
    case "b-giving": return renderBelieverGivingView(container, state, actions);
    case "b-events": return renderBelieverEventsView(container, state, actions);
    case "b-prayer": return renderBelieverPrayerView(container, state, actions);
    case "b-profile": return renderBelieverProfileView(container, state, actions);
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

function isIosStandalonePwa() {
  const ua = navigator.userAgent || "";
  const isIos = /iPad|iPhone|iPod/.test(ua) || (navigator.platform === "MacIntel" && navigator.maxTouchPoints > 1);
  const standalone = window.matchMedia?.("(display-mode: standalone)").matches || window.navigator.standalone === true;
  return isIos && standalone;
}

function activateSessionShell(profile, firebaseUser) {
  const authScreen = document.getElementById("auth-screen");
  const appShell = document.getElementById("app-shell");
  const isStaff =
    (profile.role === "PASTOR" || profile.role === "SUPER_ADMIN") &&
    profile.accountStatus === "APPROVED";
  const isApprovedBeliever = !isStaff && profile.accountStatus === "APPROVED";

  state.currentUserProfile = profile;
  state.churchId = profile.churchId || DEFAULT_CHURCH_ID;

  document.body.classList.toggle("believer-mode", !isStaff);
  document.getElementById("sidebar-role-badge").textContent = String(profile.role || "BELIEVER").replace(/_/g, " ");
  document.getElementById("user-name").textContent = profile.displayName || firebaseUser?.displayName || "Member";
  document.getElementById("user-email").textContent = profile.email || firebaseUser?.email || "";
  document.getElementById("user-avatar").textContent = initials(profile.displayName || firebaseUser?.email);
  document.getElementById("topbar-church-id").textContent = state.churchId;

  document.getElementById("believer-nav-group")?.classList.toggle("hidden", isStaff || !isApprovedBeliever);
  document.getElementById("pastor-nav-group")?.classList.toggle("hidden", !isStaff);
  document.getElementById("super-admin-nav-group")?.classList.toggle("hidden", !(isStaff && profile.role === "SUPER_ADMIN"));
  document.getElementById("believer-bottom-nav")?.classList.toggle("hidden", !isApprovedBeliever);

  authScreen.classList.add("hidden");
  appShell.classList.remove("hidden");

  if (isStaff) {
    subscribeChurchData();
    actions.navigate("overview");
  } else {
    subscribeBelieverData();
    actions.navigate(isApprovedBeliever ? "b-home" : "b-onboarding");
  }
}

function bindShellControls() {
  document.querySelectorAll(".nav-item, .bottom-nav-item").forEach((btn) => {
    btn.addEventListener("click", () => actions.navigate(btn.dataset.route));
  });

  document.getElementById("btn-open-sidebar")?.addEventListener("click", () => toggleMobileSidebar(true));
  document.getElementById("btn-close-sidebar")?.addEventListener("click", () => toggleMobileSidebar(false));
  document.getElementById("sidebar-backdrop")?.addEventListener("click", () => toggleMobileSidebar(false));
  document.getElementById("btn-close-modal")?.addEventListener("click", closeModal);
  document.getElementById("modal-root")?.addEventListener("click", (e) => {
    if (e.target.id === "modal-root") closeModal();
  });

  document.getElementById("btn-signout")?.addEventListener("click", () => actions.signOutNow());

  document.getElementById("btn-toggle-auth-mode")?.addEventListener("click", () => {
    const isSignup = state.ui.authMode !== "signup";
    state.ui.authMode = isSignup ? "signup" : "signin";
    showAuthError("");
    document.getElementById("signup-name-field")?.classList.toggle("hidden", !isSignup);
    const submitBtn = document.getElementById("btn-email-signin");
    if (submitBtn) submitBtn.textContent = isSignup ? "Create Believer Account" : "Sign In";
    const toggleBtn = document.getElementById("btn-toggle-auth-mode");
    if (toggleBtn) toggleBtn.textContent = isSignup ? "Already have an account? Sign In" : "New Believer? Create an account";
  });

  document.getElementById("btn-google-signin")?.addEventListener("click", async () => {
    showAuthError("");
    try {
      if (isIosStandalonePwa()) {
        await signInWithRedirect(auth, googleProvider);
        return;
      }
      explicitWebAuthAction = "google";
      await signInWithPopup(auth, googleProvider);
    } catch (err) {
      const code = String(err?.code || "");
      if (code === "auth/popup-blocked" || code === "auth/operation-not-supported-in-this-environment") {
        try {
          explicitWebAuthAction = "google";
          await signInWithRedirect(auth, googleProvider);
          return;
        } catch (redirErr) {
          explicitWebAuthAction = null;
          showAuthError(friendlyErrorMessage(redirErr, "Google Sign-In could not be completed. Please try again."));
          return;
        }
      }
      explicitWebAuthAction = null;
      showAuthError(friendlyErrorMessage(err, "Google Sign-In could not be completed. Please try again."));
    }
  });

  document.getElementById("email-login-form")?.addEventListener("submit", async (e) => {
    e.preventDefault();
    showAuthError("");
    const email = document.getElementById("login-email").value.trim();
    const password = document.getElementById("login-password").value;
    try {
      if (state.ui.authMode === "signup") {
        const fullName = document.getElementById("login-fullname")?.value.trim() || "";
        pendingSignupDisplayName = fullName;
        explicitWebAuthAction = "signup";
        try {
          const cred = await createUserWithEmailAndPassword(auth, email, password);
          if (fullName && cred.user) {
            await updateProfile(cred.user, { displayName: fullName });
          }
        } catch (signupErr) {
          if (String(signupErr?.code || "") === "auth/email-already-in-use") {
            // Check if this email belonged to an admin-deleted account so they can re-register cleanly
            try {
              const cred = await signInWithEmailAndPassword(auth, email, password);
              const existingUid = cred.user?.uid;
              if (existingUid) {
                const [uSnap, dSnap] = await Promise.all([
                  getDoc(doc(db, "users", existingUid)),
                  getDoc(doc(db, "deletedAccounts", existingUid))
                ]);
                if (!uSnap.exists() && dSnap.exists()) {
                  if (fullName && cred.user) {
                    await updateProfile(cred.user, { displayName: fullName }).catch(() => {});
                  }
                  return;
                }
              }
              await signOut(auth);
            } catch {
              // Fall through to normal email-already-in-use message
            }
          }
          explicitWebAuthAction = null;
          throw signupErr;
        }
      } else {
        pendingSignupDisplayName = "";
        explicitWebAuthAction = "signin";
        await signInWithEmailAndPassword(auth, email, password);
      }
    } catch (err) {
      explicitWebAuthAction = null;
      showAuthError(
        friendlyErrorMessage(
          err,
          state.ui.authMode === "signup"
            ? "Could not create account. Check your email or try a stronger password."
            : "Invalid email or password. Please try again."
        )
      );
    }
  });
}

function registerPwaServiceWorker() {
  if ("serviceWorker" in navigator) {
    window.addEventListener("load", () => {
      navigator.serviceWorker.register("./sw.js").catch(() => {
        /* ignore registration issues in restricted contexts */
      });
    });
  }
}

function boot() {
  bindShellControls();
  registerPwaServiceWorker();

  if (!isFirebaseConfigured) {
    const warn = document.getElementById("config-warning");
    warn.innerHTML =
      "<strong>Firebase web config not injected yet.</strong> Make sure <code>GOOGLE_SERVICES_JSON</code> is added in GitHub Repository Secrets and deploy via the <strong>Deploy Web Portal</strong> GitHub Action.";
    warn.classList.remove("hidden");
    document.getElementById("btn-google-signin").disabled = true;
    document.getElementById("btn-email-signin").disabled = true;
    return;
  }

  // Handle iOS Safari Google redirect result if returning from redirect sign-in
  getRedirectResult(auth)
    .then((res) => {
      if (res?.user) explicitWebAuthAction = "google";
    })
    .catch((err) => {
      if (err) showAuthError(friendlyErrorMessage(err, "Google Sign-In could not be completed."));
    });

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
      state.believerMember = null;
      state.believerFamily = null;
      document.body.classList.remove("believer-mode");
      appShell.classList.add("hidden");
      authScreen.classList.remove("hidden");
      return;
    }

    const origin = explicitWebAuthAction;
    explicitWebAuthAction = null;

    try {
      const profile = await resolveOrClaimPortalProfile(firebaseUser, origin);
      if (!profile) {
        return;
      }
      activateSessionShell(profile, firebaseUser);
    } catch (err) {
      console.error(err);
      showAuthError(friendlyErrorMessage(err, "Sign-in verification failed. Please try again."));
      await signOut(auth);
    }
  });
}

boot();
