const { initializeTestEnvironment, assertFails, assertSucceeds } = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort
    }
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated user cannot read user profile or prayers", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc("user123").get());
  await assertFails(unauthDb.collection("prayerRequests").where("uid", "==", "user123").get());
  await assertFails(unauthDb.collection("offerings").where("uid", "==", "user123").get());
});

test("Authenticated user can read own profile and query own prayers", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await db.collection("users").doc("user123").set({
      uid: "user123",
      displayName: "John Doe",
      role: "BELIEVER",
      churchId: "church_main",
      accountStatus: "APPROVED"
    });
    await db.collection("prayerRequests").doc("pr1").set({
      requestId: "pr1",
      uid: "user123",
      churchId: "church_main",
      title: "Peace",
      description: "Pray for family",
      privacy: "PASTOR_ONLY",
      status: "NEW"
    });
  });

  const authDb = testEnv.authenticatedContext("user123").firestore();
  await assertSucceeds(authDb.collection("users").doc("user123").get());
  await assertSucceeds(authDb.collection("prayerRequests").where("uid", "==", "user123").get());
});

test("Authenticated user cannot read another user's private prayer or offering", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await db.collection("prayerRequests").doc("bob_pr").set({
      requestId: "bob_pr",
      uid: "bob_456",
      churchId: "church_main",
      title: "Private",
      description: "Private prayer",
      privacy: "PASTOR_ONLY",
      status: "NEW"
    });
    await db.collection("offerings").doc("bob_tx").set({
      transactionId: "bob_tx",
      uid: "bob_456",
      churchId: "church_main",
      category: "TITHE",
      amount: 1000,
      receiptNumber: "REC-TITHE-1001"
    });
  });

  const aliceDb = testEnv.authenticatedContext("alice_123").firestore();
  await assertFails(aliceDb.collection("prayerRequests").doc("bob_pr").get());
  await assertFails(aliceDb.collection("offerings").doc("bob_tx").get());
});

test("Authenticated user cannot escalate role during update", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    await context.firestore().collection("users").doc("user123").set({
      uid: "user123",
      displayName: "John Doe",
      role: "BELIEVER",
      churchId: "church_main",
      accountStatus: "APPROVED"
    });
  });

  const authDb = testEnv.authenticatedContext("user123").firestore();
  await assertFails(
    authDb.collection("users").doc("user123").update({
      role: "SUPER_ADMIN"
    })
  );
});

test("Believer can submit PENDING offering, cannot self-approve SUCCESS, and Pastor can verify", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    await context.firestore().collection("users").doc("pastor_off").set({
      uid: "pastor_off",
      displayName: "Pastor Paul",
      role: "PASTOR",
      churchId: "church_main",
      accountStatus: "APPROVED"
    });
  });

  const aliceDb = testEnv.authenticatedContext("alice_123").firestore();
  const pastorDb = testEnv.authenticatedContext("pastor_off").firestore();

  // Believer can submit a PENDING offering claim
  await assertSucceeds(
    aliceDb.collection("offerings").doc("tx_valid").set({
      transactionId: "tx_valid",
      uid: "alice_123",
      churchId: "church_main",
      category: "TITHE",
      amount: 500,
      status: "PENDING",
      transactionReference: "UTR11223344",
      receiptNumber: "REQ-TITH-202611-0001"
    })
  );

  // Believer CANNOT create an already-SUCCESS offering or self-verify
  await assertFails(
    aliceDb.collection("offerings").doc("tx_self_paid").set({
      transactionId: "tx_self_paid",
      uid: "alice_123",
      churchId: "church_main",
      category: "TITHE",
      amount: 500,
      status: "SUCCESS",
      receiptNumber: "REC-TITH-202611-0001"
    })
  );
  await assertFails(
    aliceDb.collection("offerings").doc("tx_valid").update({
      status: "SUCCESS",
      receiptNumber: "REC-TITH-202611-0001"
    })
  );

  // Negative amount and uid spoofing remain blocked
  await assertFails(
    aliceDb.collection("offerings").doc("tx_negative").set({
      transactionId: "tx_negative",
      uid: "alice_123",
      churchId: "church_main",
      category: "TITHE",
      amount: -50,
      status: "PENDING",
      receiptNumber: "REQ-TITH-202611-0002"
    })
  );
  await assertFails(
    aliceDb.collection("offerings").doc("tx_spoof").set({
      transactionId: "tx_spoof",
      uid: "bob_456",
      churchId: "church_main",
      category: "TITHE",
      amount: 500,
      status: "PENDING",
      receiptNumber: "REQ-TITH-202611-0003"
    })
  );

  // Pastor can verify and issue official receipt number
  await assertSucceeds(
    pastorDb.collection("offerings").doc("tx_valid").update({
      status: "SUCCESS",
      receiptNumber: "REC-TITH-202611-0001"
    })
  );
});

test("Approved Pastor can publish announcements and read church prayer requests", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await db.collection("users").doc("pastor_1").set({
      uid: "pastor_1",
      displayName: "Pastor Stephen",
      role: "PASTOR",
      churchId: "church_main",
      accountStatus: "APPROVED"
    });
    await db.collection("prayerRequests").doc("pr_member").set({
      requestId: "pr_member",
      uid: "alice_123",
      churchId: "church_main",
      title: "Guidance",
      description: "Pray",
      privacy: "PASTOR_ONLY",
      status: "NEW"
    });
  });

  const pastorDb = testEnv.authenticatedContext("pastor_1").firestore();
  await assertSucceeds(
    pastorDb.collection("prayerRequests").where("churchId", "==", "church_main").get()
  );
  await assertSucceeds(
    pastorDb.collection("announcements").doc("ann_new").set({
      announcementId: "ann_new",
      churchId: "church_main",
      titleEnglish: "Fasting Prayer",
      titleTamil: "உபவாச ஜெபம்"
    })
  );
});

test("Fellowship groups allow authenticated read, pastor CRUD, and block believer/unauthenticated writes", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await db.collection("users").doc("pastor_fg").set({
      uid: "pastor_fg",
      displayName: "Pastor Daniel",
      role: "PASTOR",
      churchId: "church_main",
      accountStatus: "APPROVED"
    });
    await db.collection("users").doc("believer_fg").set({
      uid: "believer_fg",
      displayName: "Mary",
      role: "BELIEVER",
      churchId: "church_main",
      accountStatus: "APPROVED"
    });
  });

  const pastorDb = testEnv.authenticatedContext("pastor_fg").firestore();
  const believerDb = testEnv.authenticatedContext("believer_fg").firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();

  const validGroup = {
    groupId: "fg_youth_new",
    churchId: "church_main",
    nameEnglish: "Zion Youth Fellowship",
    nameTamil: "சீயோன் வாலிபர் ஐக்கியம்",
    areaZone: "North Zone",
    leaderName: "Bro. Caleb",
    leaderPhone: "+91 98765 43210",
    meetingSchedule: "Saturdays 5:00 PM",
    meetingLocation: "Youth Hall",
    memberCount: 12,
    memberIds: ["mem_1", "mem_2"],
    category: "YOUTH_MINISTRY"
  };

  // Unauthenticated cannot read or write
  await assertFails(unauthDb.collection("fellowshipGroups").doc("fg_youth_new").get());
  await assertFails(unauthDb.collection("fellowshipGroups").doc("fg_youth_new").set(validGroup));

  // Believer cannot create
  await assertFails(believerDb.collection("fellowshipGroups").doc("fg_youth_new").set(validGroup));

  // Approved Pastor can create
  await assertSucceeds(pastorDb.collection("fellowshipGroups").doc("fg_youth_new").set(validGroup));

  // Believer can read created group, but cannot update or delete
  await assertSucceeds(believerDb.collection("fellowshipGroups").doc("fg_youth_new").get());
  await assertFails(
    believerDb.collection("fellowshipGroups").doc("fg_youth_new").update({
      memberIds: ["mem_1", "mem_2", "mem_3"],
      memberCount: 13
    })
  );
  await assertFails(believerDb.collection("fellowshipGroups").doc("fg_youth_new").delete());

  // Pastor can update members and category (including OTHER_GROUP)
  await assertSucceeds(
    pastorDb.collection("fellowshipGroups").doc("fg_youth_new").update({
      memberIds: ["mem_1", "mem_2", "mem_3"],
      memberCount: 13,
      category: "OTHER_GROUP"
    })
  );

  // Pastor fails invalid category or negative memberCount
  await assertFails(
    pastorDb.collection("fellowshipGroups").doc("fg_youth_new").update({
      memberCount: -1
    })
  );

  // Pastor can delete group
  await assertSucceeds(pastorDb.collection("fellowshipGroups").doc("fg_youth_new").delete());
});

test("Church events allow authenticated read, pastor CRUD and attendee management, and block believer/unauthenticated writes", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await db.collection("users").doc("pastor_ev").set({
      uid: "pastor_ev",
      displayName: "Pastor Thomas",
      role: "PASTOR",
      churchId: "church_main",
      accountStatus: "APPROVED"
    });
    await db.collection("users").doc("believer_ev").set({
      uid: "believer_ev",
      displayName: "Esther",
      role: "BELIEVER",
      churchId: "church_main",
      accountStatus: "APPROVED"
    });
  });

  const pastorDb = testEnv.authenticatedContext("pastor_ev").firestore();
  const believerDb = testEnv.authenticatedContext("believer_ev").firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();

  const validEvent = {
    eventId: "ev_good_friday",
    churchId: "church_main",
    titleEnglish: "Good Friday Service",
    titleTamil: "புனித வெள்ளி ஆராதனை",
    eventDate: "Friday, 03 Apr 2026",
    startTime: "09:00 AM",
    endTime: "12:00 PM",
    venue: "Main Sanctuary",
    capacity: 300,
    registeredCount: 2,
    attendeeIds: ["mem_1", "mem_2"],
    category: "SPECIAL_FESTIVAL"
  };

  // Unauthenticated denied
  await assertFails(unauthDb.collection("events").doc("ev_good_friday").get());
  await assertFails(unauthDb.collection("events").doc("ev_good_friday").set(validEvent));

  // Believer cannot create
  await assertFails(believerDb.collection("events").doc("ev_good_friday").set(validEvent));

  // Pastor can create
  await assertSucceeds(pastorDb.collection("events").doc("ev_good_friday").set(validEvent));

  // Believer can read, cannot spoof other members, and can toggle own UID RSVP
  await assertSucceeds(believerDb.collection("events").doc("ev_good_friday").get());
  await assertFails(
    believerDb.collection("events").doc("ev_good_friday").update({
      attendeeIds: ["mem_1", "mem_2", "mem_3"],
      registeredCount: 3
    })
  );
  await assertSucceeds(
    believerDb.collection("events").doc("ev_good_friday").update({
      attendeeIds: ["mem_1", "mem_2", "believer_ev"],
      registeredCount: 3
    })
  );
  await assertFails(believerDb.collection("events").doc("ev_good_friday").delete());

  // Pastor can update attendees & category
  await assertSucceeds(
    pastorDb.collection("events").doc("ev_good_friday").update({
      attendeeIds: ["mem_1", "mem_2", "mem_3"],
      registeredCount: 3,
      category: "SUNDAY_SERVICE"
    })
  );

  // Pastor fails invalid capacity
  await assertFails(
    pastorDb.collection("events").doc("ev_good_friday").update({
      capacity: 0
    })
  );

  // Pastor can delete event
  await assertSucceeds(pastorDb.collection("events").doc("ev_good_friday").delete());
});

test("Pastors can publish/delete announcements and sermons, Super Admin manages church config and audit logs", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await db.collection("users").doc("admin_cfg").set({
      uid: "admin_cfg",
      displayName: "Super Admin",
      role: "SUPER_ADMIN",
      churchId: "church_main",
      accountStatus: "APPROVED"
    });
    await db.collection("users").doc("pastor_cfg").set({
      uid: "pastor_cfg",
      displayName: "Pastor John",
      role: "PASTOR",
      churchId: "church_main",
      accountStatus: "APPROVED"
    });
    await db.collection("users").doc("believer_cfg").set({
      uid: "believer_cfg",
      displayName: "Believer Luke",
      role: "BELIEVER",
      churchId: "church_main",
      accountStatus: "APPROVED"
    });
  });

  const adminDb = testEnv.authenticatedContext("admin_cfg").firestore();
  const pastorDb = testEnv.authenticatedContext("pastor_cfg").firestore();
  const believerDb = testEnv.authenticatedContext("believer_cfg").firestore();

  // Pastor can publish & delete announcement and sermon
  await assertSucceeds(
    pastorDb.collection("announcements").doc("ann_del").set({
      announcementId: "ann_del",
      churchId: "church_main",
      titleEnglish: "Midweek Bible Study"
    })
  );
  await assertSucceeds(pastorDb.collection("announcements").doc("ann_del").delete());

  await assertSucceeds(
    pastorDb.collection("sermons").doc("serm_del").set({
      sermonId: "serm_del",
      churchId: "church_main",
      titleEnglish: "Grace Abounds",
      speakerName: "Pastor John"
    })
  );
  await assertFails(believerDb.collection("sermons").doc("serm_del").delete());
  await assertSucceeds(pastorDb.collection("sermons").doc("serm_del").delete());

  // Only Super Admin can update church config, and schema must be valid
  const validChurch = {
    churchId: "church_main",
    name: "Grace Baptist Church",
    defaultLanguage: "en",
    monthlyDuesAmount: 500
  };
  await assertFails(pastorDb.collection("churches").doc("church_main").set(validChurch));
  await assertFails(believerDb.collection("churches").doc("church_main").set(validChurch));
  await assertSucceeds(adminDb.collection("churches").doc("church_main").set(validChurch));
  await assertFails(
    adminDb.collection("churches").doc("church_main").set({
      ...validChurch,
      monthlyDuesAmount: -10
    })
  );

  // Audit logs: actorUid must match caller, immutable after creation, readable only by Super Admin
  await assertFails(
    pastorDb.collection("auditLogs").doc("log_spoof").set({
      logId: "log_spoof",
      churchId: "church_main",
      action: "Spoofed log",
      actorUid: "someone_else"
    })
  );
  await assertSucceeds(
    adminDb.collection("auditLogs").doc("log_ok").set({
      logId: "log_ok",
      churchId: "church_main",
      action: "Saved church config",
      actorUid: "admin_cfg",
      status: "SUCCESS"
    })
  );
  await assertSucceeds(adminDb.collection("auditLogs").where("churchId", "==", "church_main").get());
  await assertFails(believerDb.collection("auditLogs").doc("log_ok").get());
  await assertFails(adminDb.collection("auditLogs").doc("log_ok").delete());
});

test("Pastoral care alerts allow believer own request, pastor read/status update, and block cross-user tampering", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await db.collection("users").doc("pastor_pc").set({
      uid: "pastor_pc",
      displayName: "Pastor Paul",
      role: "PASTOR",
      churchId: "church_main",
      accountStatus: "APPROVED"
    });
    await db.collection("users").doc("believer_pc").set({
      uid: "believer_pc",
      displayName: "Mary",
      role: "BELIEVER",
      churchId: "church_main",
      accountStatus: "APPROVED"
    });
  });

  const pastorDb = testEnv.authenticatedContext("pastor_pc").firestore();
  const believerDb = testEnv.authenticatedContext("believer_pc").firestore();
  const otherDb = testEnv.authenticatedContext("other_pc").firestore();

  const validAlert = {
    alertId: "pca_1",
    churchId: "church_main",
    memberUid: "believer_pc",
    memberName: "Mary",
    careType: "HOSPITAL_VISIT",
    status: "PENDING"
  };

  await assertSucceeds(believerDb.collection("pastoralCareAlerts").doc("pca_1").set(validAlert));
  await assertFails(otherDb.collection("pastoralCareAlerts").doc("pca_1").get());
  await assertSucceeds(pastorDb.collection("pastoralCareAlerts").doc("pca_1").get());
  await assertFails(believerDb.collection("pastoralCareAlerts").doc("pca_1").update({ status: "VISITED" }));
  await assertSucceeds(pastorDb.collection("pastoralCareAlerts").doc("pca_1").update({ status: "VISITED" }));
});

test("First user cannot hijack existing claimed church admin as SUPER_ADMIN", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await db.collection("churches").doc("church_main").set({
      churchId: "church_main",
      name: "Grace Baptist Church",
      defaultLanguage: "en",
      adminUid: "real_owner_uid"
    });
  });

  const intruderDb = testEnv.authenticatedContext("intruder_uid", { email: "intruder@example.com" }).firestore();
  await assertFails(
    intruderDb.collection("users").doc("intruder_uid").set({
      uid: "intruder_uid",
      displayName: "Intruder",
      role: "SUPER_ADMIN",
      churchId: "church_main",
      accountStatus: "APPROVED"
    })
  );
  await assertSucceeds(
    intruderDb.collection("users").doc("intruder_uid").set({
      uid: "intruder_uid",
      displayName: "Regular Member",
      role: "BELIEVER",
      churchId: "church_main",
      accountStatus: "PENDING"
    })
  );
});

test("Super Admin can create Pastor accounts and Pastor invites while Believers cannot forge Pastor invites", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await db.collection("users").doc("admin_pastor_mgr").set({
      uid: "admin_pastor_mgr",
      displayName: "Super Admin",
      role: "SUPER_ADMIN",
      churchId: "church_main",
      accountStatus: "APPROVED"
    });
    await db.collection("users").doc("believer_pastor_test").set({
      uid: "believer_pastor_test",
      displayName: "Believer",
      role: "BELIEVER",
      churchId: "church_main",
      accountStatus: "APPROVED"
    });
  });

  const adminDb = testEnv.authenticatedContext("admin_pastor_mgr").firestore();
  const believerDb = testEnv.authenticatedContext("believer_pastor_test").firestore();
  const invitedPastorDb = testEnv.authenticatedContext("invited_pastor_uid", { email: "pastor.john@church.org" }).firestore();

  // Believer cannot create a Pastor account or Pastor invite
  await assertFails(
    believerDb.collection("users").doc("new_pastor_uid").set({
      uid: "new_pastor_uid",
      displayName: "Fake Pastor",
      role: "PASTOR",
      churchId: "church_main",
      accountStatus: "APPROVED"
    })
  );
  await assertFails(
    believerDb.collection("pastorInvites").doc("email_fake@church.org").set({
      emailLower: "fake@church.org",
      role: "PASTOR"
    })
  );

  // Super Admin can directly create an approved Pastor user profile and invite
  await assertSucceeds(
    adminDb.collection("users").doc("new_pastor_uid").set({
      uid: "new_pastor_uid",
      displayName: "Pastor Samuel",
      email: "pastor.samuel@church.org",
      role: "PASTOR",
      churchId: "church_main",
      accountStatus: "APPROVED",
      profileCompleted: true
    })
  );
  await assertSucceeds(
    adminDb.collection("pastorInvites").doc("email_pastor.john@church.org").set({
      inviteId: "email_pastor.john@church.org",
      churchId: "church_main",
      displayName: "Pastor John",
      emailLower: "pastor.john@church.org",
      role: "PASTOR",
      accountStatus: "APPROVED"
    })
  );

  // Invited Pastor can read their invite and create their own PASTOR profile
  await assertSucceeds(invitedPastorDb.collection("pastorInvites").doc("email_pastor.john@church.org").get());
  await assertSucceeds(
    invitedPastorDb.collection("users").doc("invited_pastor_uid").set({
      uid: "invited_pastor_uid",
      displayName: "Pastor John",
      email: "pastor.john@church.org",
      role: "PASTOR",
      churchId: "church_main",
      accountStatus: "APPROVED",
      profileCompleted: true
    })
  );
});

test("Family-shared subscriptions allow spouse with matching familyId to read and pay once, block non-family users and familyId spoofing", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await db.collection("users").doc("pastor_fam").set({
      uid: "pastor_fam",
      displayName: "Pastor Daniel",
      role: "PASTOR",
      churchId: "church_main",
      accountStatus: "APPROVED"
    });
    await db.collection("users").doc("head_uid").set({
      uid: "head_uid",
      displayName: "Head Samuel",
      role: "BELIEVER",
      churchId: "church_main",
      accountStatus: "APPROVED",
      familyId: "fam_head_uid"
    });
    await db.collection("users").doc("spouse_uid").set({
      uid: "spouse_uid",
      displayName: "Spouse Martha",
      role: "BELIEVER",
      churchId: "church_main",
      accountStatus: "APPROVED",
      familyId: "fam_head_uid"
    });
    await db.collection("users").doc("stranger_uid").set({
      uid: "stranger_uid",
      displayName: "Other Believer",
      role: "BELIEVER",
      churchId: "church_main",
      accountStatus: "APPROVED",
      familyId: "fam_stranger_uid"
    });
  });

  const pastorDb = testEnv.authenticatedContext("pastor_fam").firestore();
  const spouseDb = testEnv.authenticatedContext("spouse_uid").firestore();
  const headDb = testEnv.authenticatedContext("head_uid").firestore();
  const strangerDb = testEnv.authenticatedContext("stranger_uid").firestore();

  // Stranger cannot spoof head's familyId on own /users profile
  await assertFails(
    strangerDb.collection("users").doc("stranger_uid").update({
      familyId: "fam_head_uid"
    })
  );

  // Checking a nonexistent monthly bill returns cleanly (exists=false) for family generation / self-pay
  await assertSucceeds(pastorDb.collection("subscriptions").doc("sub_fam_head_uid_2099_01").get());
  await assertSucceeds(spouseDb.collection("subscriptions").doc("sub_fam_head_uid_2099_01").get());

  // Pastor generates 1 monthly subscription bill for the family
  const subId = "sub_fam_head_uid_2026_11";
  await assertSucceeds(
    pastorDb.collection("subscriptions").doc(subId).set({
      subscriptionId: subId,
      churchId: "church_main",
      uid: "head_uid",
      familyId: "fam_head_uid",
      familyName: "Head Samuel Family",
      familyMemberCount: 3,
      memberName: "Head Samuel",
      monthYear: "November 2026",
      amountDue: 500,
      amountPaid: 0,
      status: "PENDING",
      dueDate: "10 Nov 2026"
    })
  );

  // Non-family believer cannot read or pay the family's subscription
  await assertFails(strangerDb.collection("subscriptions").doc(subId).get());
  await assertFails(
    strangerDb.collection("subscriptions").doc(subId).update({
      status: "PAID",
      amountPaid: 500
    })
  );

  // Linked spouse CANNOT directly self-mark PAID without Pastor/Admin verification
  await assertSucceeds(spouseDb.collection("subscriptions").doc(subId).get());
  await assertFails(
    spouseDb.collection("subscriptions").doc(subId).update({
      status: "PAID",
      amountPaid: 500,
      paidByUid: "spouse_uid",
      receiptNumber: "REC-SUB-202611-0001"
    })
  );

  // Linked spouse CAN submit payment proof (PENDING_VERIFICATION, amountPaid: 0)
  await assertSucceeds(
    spouseDb.collection("subscriptions").doc(subId).update({
      status: "PENDING_VERIFICATION",
      amountPaid: 0,
      paidDate: "05 Nov 2026",
      paidByUid: "spouse_uid",
      paidByName: "Spouse Martha",
      paymentMethod: "UPI_ONLINE",
      transactionReference: "UTR99887766",
      receiptNumber: "REQ-SUB-202611-0001"
    })
  );

  // Pastor verifies and marks the household subscription officially PAID
  await assertSucceeds(
    pastorDb.collection("subscriptions").doc(subId).update({
      status: "PAID",
      amountPaid: 500,
      paidDate: "05 Nov 2026",
      paidByUid: "spouse_uid",
      paidByName: "Spouse Martha",
      paymentMethod: "UPI_ONLINE",
      receiptNumber: "REC-SUB-202611-0001"
    })
  );

  // Head of family can read and query the PAID household subscription (both by uid and by familyId)
  await assertSucceeds(headDb.collection("subscriptions").doc(subId).get());
  await assertSucceeds(headDb.collection("subscriptions").where("uid", "==", "head_uid").get());
  await assertSucceeds(headDb.collection("subscriptions").where("familyId", "==", "fam_head_uid").get());
  await assertSucceeds(spouseDb.collection("subscriptions").where("familyId", "==", "fam_head_uid").get());

  // Spouse cannot reassign familyId to hijack another family's bill
  await assertFails(
    spouseDb.collection("subscriptions").doc(subId).update({
      familyId: "fam_stranger_uid"
    })
  );
});

test("Families collection protects household head, dependent members, and shared subscription status", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await db.collection("users").doc("pastor_family").set({
      uid: "pastor_family",
      displayName: "Pastor Paul",
      role: "PASTOR",
      churchId: "church_main",
      accountStatus: "APPROVED"
    });
    await db.collection("users").doc("fam_head_u1").set({
      uid: "fam_head_u1",
      displayName: "David Jacob",
      role: "BELIEVER",
      churchId: "church_main",
      accountStatus: "APPROVED",
      familyId: "fam_fam_head_u1"
    });
    await db.collection("users").doc("fam_spouse_u2").set({
      uid: "fam_spouse_u2",
      displayName: "Mary Jacob",
      role: "BELIEVER",
      churchId: "church_main",
      accountStatus: "APPROVED",
      familyId: "fam_fam_head_u1"
    });
    await db.collection("users").doc("outsider_u3").set({
      uid: "outsider_u3",
      displayName: "Outsider",
      role: "BELIEVER",
      churchId: "church_main",
      accountStatus: "APPROVED",
      familyId: "fam_outsider_u3"
    });
  });

  const pastorDb = testEnv.authenticatedContext("pastor_family").firestore();
  const headDb = testEnv.authenticatedContext("fam_head_u1").firestore();
  const spouseDb = testEnv.authenticatedContext("fam_spouse_u2").firestore();
  const outsiderDb = testEnv.authenticatedContext("outsider_u3").firestore();

  const famId = "fam_fam_head_u1";
  const familyDoc = {
    familyId: famId,
    churchId: "church_main",
    familyName: "Jacob Household",
    headUid: "fam_head_u1",
    headMemberId: "mem_fam_head_u1",
    headName: "David Jacob",
    dependentMembers: [
      { id: "dep_1", name: "Luke Jacob", relationship: "Son", baptismStatus: "NOT_BAPTIZED" }
    ],
    linkedMemberUids: ["fam_head_u1", "fam_spouse_u2"],
    sharedSubscriptionStatus: "PENDING"
  };

  // Outsider cannot spoof creating another user's family
  await assertFails(outsiderDb.collection("families").doc(famId).set(familyDoc));

  // Household head can create their own Family entity
  await assertSucceeds(headDb.collection("families").doc(famId).set(familyDoc));

  // Linked spouse and Pastor can read the Family entity; outsider is denied
  await assertSucceeds(spouseDb.collection("families").doc(famId).get());
  await assertSucceeds(pastorDb.collection("families").doc(famId).get());
  await assertFails(outsiderDb.collection("families").doc(famId).get());

  // Linked spouse can add a dependent and set PENDING_VERIFICATION, but CANNOT self-mark PAID
  await assertFails(
    spouseDb.collection("families").doc(famId).update({
      sharedSubscriptionStatus: "PAID"
    })
  );
  await assertSucceeds(
    spouseDb.collection("families").doc(famId).update({
      dependentMembers: [
        { id: "dep_1", name: "Luke Jacob", relationship: "Son", baptismStatus: "NOT_BAPTIZED" },
        { id: "dep_2", name: "Hannah Jacob", relationship: "Daughter", baptismStatus: "NOT_BAPTIZED" }
      ],
      sharedSubscriptionStatus: "PENDING_VERIFICATION",
      lastPaidByUid: "fam_spouse_u2",
      lastPaidByName: "Mary Jacob"
    })
  );

  // Pastor verifies and marks sharedSubscriptionStatus as PAID
  await assertSucceeds(
    pastorDb.collection("families").doc(famId).update({
      sharedSubscriptionStatus: "PAID"
    })
  );

  // Outsider cannot modify or delete the family entity
  await assertFails(outsiderDb.collection("families").doc(famId).update({ sharedSubscriptionStatus: "WAIVED" }));
  await assertFails(headDb.collection("families").doc(famId).delete());
});

test("MemberLookup protects privacy against listing/spoofing and enforces photo size limits", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await db.collection("users").doc("pastor_lk").set({
      uid: "pastor_lk",
      displayName: "Pastor Daniel",
      role: "PASTOR",
      churchId: "church_main",
      accountStatus: "APPROVED"
    });
    await db.collection("users").doc("alice_lk").set({
      uid: "alice_lk",
      displayName: "Alice",
      role: "BELIEVER",
      churchId: "church_main",
      accountStatus: "APPROVED",
      familyId: "fam_alice_lk"
    });
    await db.collection("users").doc("bob_lk").set({
      uid: "bob_lk",
      displayName: "Bob",
      role: "BELIEVER",
      churchId: "church_main",
      accountStatus: "APPROVED",
      familyId: "fam_bob_lk"
    });
  });

  const pastorDb = testEnv.authenticatedContext("pastor_lk").firestore();
  const aliceDb = testEnv.authenticatedContext("alice_lk").firestore();
  const bobDb = testEnv.authenticatedContext("bob_lk").firestore();

  const tinyPhoto = "data:image/jpeg;base64,/9j/4AAQSkZJRgABAQEASABIAAD/";
  const oversizedPhoto = "data:image/jpeg;base64," + "A".repeat(200500);

  // Alice creates her own lookup index & believer profile with valid compressed photo
  await assertSucceeds(
    aliceDb.collection("memberLookup").doc("id_GAG-2026-0101").set({
      uid: "alice_lk",
      memberId: "mem_alice_lk",
      membershipId: "GAG-2026-0101",
      churchId: "church_main",
      fullName: "Alice",
      phoneNumber: "9876543210",
      profilePhotoUrl: tinyPhoto
    })
  );
  await assertSucceeds(
    aliceDb.collection("believers").doc("mem_alice_lk").set({
      memberId: "mem_alice_lk",
      uid: "alice_lk",
      churchId: "church_main",
      membershipId: "GAG-2026-0101",
      fullName: "Alice",
      profilePhotoUrl: tinyPhoto
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc("alice_lk").update({
      photoUrl: tinyPhoto
    })
  );

  // Oversized (>200,000 chars) photos are rejected across users, believers, and memberLookup
  await assertFails(
    aliceDb.collection("users").doc("alice_lk").update({
      photoUrl: oversizedPhoto
    })
  );
  await assertFails(
    aliceDb.collection("believers").doc("mem_alice_lk").update({
      profilePhotoUrl: oversizedPhoto
    })
  );
  await assertFails(
    aliceDb.collection("memberLookup").doc("phone_9876543210").set({
      uid: "alice_lk",
      churchId: "church_main",
      profilePhotoUrl: oversizedPhoto
    })
  );

  // Bob can exact-get Alice's lookup doc, CANNOT list/scrape memberLookup, and CANNOT overwrite Alice's lookup doc
  await assertSucceeds(bobDb.collection("memberLookup").doc("id_GAG-2026-0101").get());
  await assertFails(bobDb.collection("memberLookup").where("churchId", "==", "church_main").get());
  await assertFails(
    bobDb.collection("memberLookup").doc("id_GAG-2026-0101").set({
      uid: "alice_lk",
      churchId: "church_main",
      fullName: "Hijacked"
    })
  );

  // Pastor CAN list memberLookup and update a lookup doc
  await assertSucceeds(pastorDb.collection("memberLookup").where("churchId", "==", "church_main").get());
  await assertSucceeds(
    pastorDb.collection("memberLookup").doc("id_GAG-2026-0101").update({
      fullName: "Alice Verified"
    })
  );
});

test("Family head can connect another believer, linked believer can adopt familyId, and head transfer is restricted", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await db.collection("users").doc("head_con").set({
      uid: "head_con",
      displayName: "Father Samuel",
      role: "BELIEVER",
      churchId: "church_main",
      accountStatus: "APPROVED",
      familyId: "fam_head_con"
    });
    await db.collection("users").doc("rel_con").set({
      uid: "rel_con",
      displayName: "Mother Ruth",
      role: "BELIEVER",
      churchId: "church_main",
      accountStatus: "APPROVED",
      familyId: "fam_rel_con"
    });
    await db.collection("users").doc("stranger_con").set({
      uid: "stranger_con",
      displayName: "Stranger",
      role: "BELIEVER",
      churchId: "church_main",
      accountStatus: "APPROVED",
      familyId: "fam_stranger_con"
    });
  });

  const headDb = testEnv.authenticatedContext("head_con").firestore();
  const relDb = testEnv.authenticatedContext("rel_con").firestore();
  const strangerDb = testEnv.authenticatedContext("stranger_con").firestore();
  const famId = "fam_head_con";

  await assertSucceeds(
    headDb.collection("families").doc(famId).set({
      familyId: famId,
      churchId: "church_main",
      familyName: "Samuel Family",
      headUid: "head_con",
      headMemberId: "mem_head_con",
      headName: "Father Samuel",
      dependentMembers: [
        {
          id: "linked_rel_con",
          name: "Mother Ruth",
          relationship: "Mother",
          linkedUid: "rel_con",
          membershipId: "GAG-2026-0202"
        }
      ],
      linkedMemberUids: ["head_con", "rel_con"],
      sharedSubscriptionStatus: "PENDING"
    })
  );

  // Linked believer can read /families/{famId} and adopt familyId onto their own /users/{uid}
  await assertSucceeds(relDb.collection("families").doc(famId).get());
  await assertSucceeds(
    relDb.collection("users").doc("rel_con").update({
      familyId: famId
    })
  );

  // Stranger cannot adopt famId since they are not in linkedMemberUids
  await assertFails(
    strangerDb.collection("users").doc("stranger_con").update({
      familyId: famId
    })
  );

  // Non-head linked member CANNOT hijack headUid
  await assertFails(
    relDb.collection("families").doc(famId).update({
      headUid: "rel_con",
      headName: "Mother Ruth"
    })
  );

  // Current Head CAN transfer headUid to rel_con (already in linkedMemberUids)
  await assertSucceeds(
    headDb.collection("families").doc(famId).update({
      headUid: "rel_con",
      headName: "Mother Ruth",
      dependentMembers: [
        {
          id: "linked_head_con",
          name: "Father Samuel",
          relationship: "Father",
          linkedUid: "head_con",
          membershipId: "GAG-2026-0201"
        }
      ],
      linkedMemberUids: ["head_con", "rel_con"]
    })
  );
});

test("Daily verses, auto daily verse config, church update metadata, and fcmToken follow role & validation rules", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await db.collection("users").doc("admin_dv").set({
      uid: "admin_dv",
      displayName: "Super Admin",
      role: "SUPER_ADMIN",
      churchId: "church_main",
      accountStatus: "APPROVED"
    });
    await db.collection("users").doc("pastor_dv").set({
      uid: "pastor_dv",
      displayName: "Pastor Thomas",
      role: "PASTOR",
      churchId: "church_main",
      accountStatus: "APPROVED"
    });
    await db.collection("users").doc("believer_dv").set({
      uid: "believer_dv",
      displayName: "Believer Sarah",
      role: "BELIEVER",
      churchId: "church_main",
      accountStatus: "APPROVED"
    });
  });

  const adminDb = testEnv.authenticatedContext("admin_dv").firestore();
  const pastorDb = testEnv.authenticatedContext("pastor_dv").firestore();
  const believerDb = testEnv.authenticatedContext("believer_dv").firestore();

  // Pastor can configure Auto Verse Daily; Believer cannot
  await assertFails(
    believerDb.collection("dailyVerseConfig").doc("church_main").set({
      churchId: "church_main",
      autoDailyEnabled: false,
      updatedByUid: "believer_dv"
    })
  );
  await assertSucceeds(
    pastorDb.collection("dailyVerseConfig").doc("church_main").set({
      churchId: "church_main",
      autoDailyEnabled: true,
      rotationHour: 6,
      updatedByName: "Pastor Thomas",
      updatedByUid: "pastor_dv"
    })
  );
  await assertSucceeds(believerDb.collection("dailyVerseConfig").doc("church_main").get());

  // Pastor can publish & delete custom Bible verse; Believer can read but cannot write/delete
  const versePayload = {
    verseId: "verse_custom_1",
    churchId: "church_main",
    bookReference: "Psalm 23:1",
    textEnglish: "The Lord is my shepherd; I shall not want.",
    textTamil: "கர்த்தர் என் மேய்ப்பராயிருக்கிறார்.",
    pinDateKey: "2026-11-18",
    publishedByPastor: "Pastor Thomas"
  };
  await assertFails(believerDb.collection("bibleVerses").doc("verse_custom_1").set(versePayload));
  await assertSucceeds(pastorDb.collection("bibleVerses").doc("verse_custom_1").set(versePayload));
  await assertSucceeds(believerDb.collection("bibleVerses").doc("verse_custom_1").get());
  await assertFails(believerDb.collection("bibleVerses").doc("verse_custom_1").delete());
  await assertSucceeds(pastorDb.collection("bibleVerses").doc("verse_custom_1").delete());

  // Super Admin can save APK release updater metadata in ChurchConfig; invalid versionCode rejected
  await assertSucceeds(
    adminDb.collection("churches").doc("church_main").set({
      churchId: "church_main",
      name: "GRACE AG",
      defaultLanguage: "en",
      latestVersionCode: 2,
      latestVersionName: "1.1",
      updateDownloadUrl: "https://github.com/graceag/app/releases/download/v1.1/grace-ag.apk",
      updateReleaseNotes: "Added daily auto Bible verse and push notifications.",
      forceUpdate: false
    })
  );
  await assertFails(
    adminDb.collection("churches").doc("church_main").set({
      churchId: "church_main",
      name: "GRACE AG",
      defaultLanguage: "en",
      latestVersionCode: 0
    })
  );

  // User can save valid fcmToken, oversized token rejected
  await assertSucceeds(
    believerDb.collection("users").doc("believer_dv").update({
      fcmToken: "fcm_token_sample_123456"
    })
  );
  await assertFails(
    believerDb.collection("users").doc("believer_dv").update({
      fcmToken: "T".repeat(600)
    })
  );
});

test("Church celebrations allow all members to view birthdays and send wishes, block tampering, and let Pastor/Admin manage", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await db.collection("users").doc("pastor_bd").set({
      uid: "pastor_bd",
      displayName: "Pastor Thomas",
      role: "PASTOR",
      churchId: "church_main",
      accountStatus: "APPROVED"
    });
    await db.collection("users").doc("member_a").set({
      uid: "member_a",
      displayName: "Sister Ruth",
      role: "BELIEVER",
      churchId: "church_main",
      accountStatus: "APPROVED"
    });
    await db.collection("users").doc("member_b").set({
      uid: "member_b",
      displayName: "Brother Paul",
      role: "BELIEVER",
      churchId: "church_main",
      accountStatus: "APPROVED"
    });
  });

  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const pastorDb = testEnv.authenticatedContext("pastor_bd").firestore();
  const memberADb = testEnv.authenticatedContext("member_a").firestore();
  const memberBDb = testEnv.authenticatedContext("member_b").firestore();

  const bdayA = {
    celebrationId: "bday_member_a",
    churchId: "church_main",
    memberUid: "member_a",
    memberName: "Sister Ruth",
    profilePhotoUrl: "",
    type: "BIRTHDAY",
    monthDay: "11-19",
    displayDate: "19 Nov",
    wishCount: 0,
    wishedByUids: [],
    recentWishes: []
  };

  // Unauthenticated cannot read or write
  await assertFails(unauthDb.collection("churchCelebrations").doc("bday_member_a").set(bdayA));

  // Member B cannot create a birthday record claiming to be Member A
  await assertFails(memberBDb.collection("churchCelebrations").doc("bday_member_a").set(bdayA));

  // Member A can sync their own birthday record
  await assertSucceeds(memberADb.collection("churchCelebrations").doc("bday_member_a").set(bdayA));

  // Invalid monthDay rejected even for Pastor
  await assertFails(
    pastorDb.collection("churchCelebrations").doc("bday_bad").set({
      ...bdayA,
      celebrationId: "bday_bad",
      memberUid: "custom_1",
      monthDay: "13-45"
    })
  );

  // All authenticated church members can read Member A's birthday
  await assertSucceeds(memberBDb.collection("churchCelebrations").doc("bday_member_a").get());
  await assertSucceeds(memberBDb.collection("churchCelebrations").where("churchId", "==", "church_main").get());

  // Member B can send a birthday wish (adding only their own UID)
  await assertSucceeds(
    memberBDb.collection("churchCelebrations").doc("bday_member_a").update({
      wishCount: 1,
      wishedByUids: ["member_b"],
      recentWishes: [
        {
          senderUid: "member_b",
          senderName: "Brother Paul",
          message: "Happy Birthday Sister Ruth! God bless you!",
          createdAtText: "19 Nov, 09:00 AM"
        }
      ]
    })
  );

  // Member B CANNOT spoof another member's UID in wishedByUids
  await assertFails(
    memberBDb.collection("churchCelebrations").doc("bday_member_a").update({
      wishCount: 2,
      wishedByUids: ["member_b", "fake_uid"],
      recentWishes: []
    })
  );

  // Member B CANNOT tamper with memberName or monthDay or delete the record
  await assertFails(
    memberBDb.collection("churchCelebrations").doc("bday_member_a").update({
      memberName: "Hacked Name"
    })
  );
  await assertFails(memberBDb.collection("churchCelebrations").doc("bday_member_a").delete());

  // Pastor can create an anniversary and delete celebrations
  await assertSucceeds(
    pastorDb.collection("churchCelebrations").doc("anniv_couple1").set({
      celebrationId: "anniv_couple1",
      churchId: "church_main",
      memberUid: "custom_couple1",
      memberName: "Bro. David & Sis. Esther",
      profilePhotoUrl: "",
      type: "WEDDING_ANNIVERSARY",
      monthDay: "11-22",
      displayDate: "22 Nov",
      wishCount: 0,
      wishedByUids: [],
      recentWishes: []
    })
  );
  await assertSucceeds(pastorDb.collection("churchCelebrations").doc("anniv_couple1").delete());
});

test("Pastor and Super Admin user approval, suspension, and permanent deletion enforce role hierarchy and cascade cleanup", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await db.collection("users").doc("admin_1").set({
      uid: "admin_1",
      displayName: "Primary Super Admin",
      role: "SUPER_ADMIN",
      churchId: "church_main",
      accountStatus: "APPROVED"
    });
    await db.collection("users").doc("admin_2").set({
      uid: "admin_2",
      displayName: "Second Super Admin",
      role: "SUPER_ADMIN",
      churchId: "church_main",
      accountStatus: "APPROVED"
    });
    await db.collection("users").doc("pastor_1").set({
      uid: "pastor_1",
      displayName: "Senior Pastor",
      role: "PASTOR",
      churchId: "church_main",
      accountStatus: "APPROVED"
    });
    await db.collection("users").doc("pastor_2").set({
      uid: "pastor_2",
      displayName: "Associate Pastor",
      role: "PASTOR",
      churchId: "church_main",
      accountStatus: "APPROVED"
    });
    await db.collection("users").doc("believer_1").set({
      uid: "believer_1",
      displayName: "Sister Hannah",
      role: "BELIEVER",
      churchId: "church_main",
      accountStatus: "PENDING"
    });
    await db.collection("users").doc("believer_2").set({
      uid: "believer_2",
      displayName: "Brother Caleb",
      role: "BELIEVER",
      churchId: "church_main",
      accountStatus: "APPROVED"
    });

    // Related records for believer_1 cascade delete
    await db.collection("believers").doc("mem_believer_1").set({
      memberId: "mem_believer_1",
      uid: "believer_1",
      churchId: "church_main",
      fullName: "Sister Hannah"
    });
    await db.collection("membershipApplications").doc("believer_1").set({
      applicationId: "believer_1",
      uid: "believer_1",
      churchId: "church_main",
      fullName: "Sister Hannah",
      status: "PENDING"
    });
    await db.collection("families").doc("fam_believer_1").set({
      familyId: "fam_believer_1",
      churchId: "church_main",
      headUid: "believer_1",
      linkedMemberUids: ["believer_1"],
      sharedSubscriptionStatus: "PENDING"
    });
    await db.collection("memberLookup").doc("believer_1").set({
      uid: "believer_1",
      churchId: "church_main",
      fullName: "Sister Hannah"
    });
    await db.collection("prayerRequests").doc("pr_b1").set({
      requestId: "pr_b1",
      uid: "believer_1",
      churchId: "church_main",
      title: "Family",
      description: "Pray for family",
      privacy: "PASTOR_ONLY",
      status: "NEW"
    });
    await db.collection("pastoralCareAlerts").doc("pca_b1").set({
      alertId: "pca_b1",
      churchId: "church_main",
      memberUid: "believer_1",
      memberName: "Sister Hannah",
      careType: "COUNSELING",
      status: "PENDING"
    });
    await db.collection("churchCelebrations").doc("bday_believer_1").set({
      celebrationId: "bday_believer_1",
      churchId: "church_main",
      memberUid: "believer_1",
      memberName: "Sister Hannah",
      type: "BIRTHDAY",
      monthDay: "05-14",
      displayDate: "14 May",
      wishCount: 0,
      wishedByUids: [],
      recentWishes: []
    });
  });

  const adminDb = testEnv.authenticatedContext("admin_1").firestore();
  const pastorDb = testEnv.authenticatedContext("pastor_1").firestore();
  const believerDb = testEnv.authenticatedContext("believer_2").firestore();

  // Pastor can approve, suspend, and reactivate a BELIEVER (without changing role)
  await assertSucceeds(
    pastorDb.collection("users").doc("believer_1").update({
      accountStatus: "APPROVED",
      profileCompleted: true
    })
  );
  await assertSucceeds(
    pastorDb.collection("users").doc("believer_1").update({
      accountStatus: "SUSPENDED"
    })
  );
  await assertSucceeds(
    pastorDb.collection("users").doc("believer_1").update({
      accountStatus: "APPROVED"
    })
  );

  // Pastor CANNOT escalate a BELIEVER to PASTOR or SUPER_ADMIN
  await assertFails(
    pastorDb.collection("users").doc("believer_1").update({
      role: "PASTOR"
    })
  );

  // Pastor CANNOT suspend or delete another PASTOR, a SUPER_ADMIN, or self
  await assertFails(pastorDb.collection("users").doc("pastor_2").update({ accountStatus: "SUSPENDED" }));
  await assertFails(pastorDb.collection("users").doc("pastor_2").delete());
  await assertFails(pastorDb.collection("users").doc("admin_1").update({ accountStatus: "SUSPENDED" }));
  await assertFails(pastorDb.collection("users").doc("admin_1").delete());
  await assertFails(pastorDb.collection("users").doc("pastor_1").delete());

  // Believer CANNOT delete any user
  await assertFails(believerDb.collection("users").doc("believer_1").delete());
  await assertFails(believerDb.collection("users").doc("believer_2").delete());

  // Pastor CAN permanently delete a BELIEVER and cascade-delete all related records
  await assertSucceeds(pastorDb.collection("believers").doc("mem_believer_1").delete());
  await assertSucceeds(pastorDb.collection("membershipApplications").doc("believer_1").delete());
  await assertSucceeds(pastorDb.collection("families").doc("fam_believer_1").delete());
  await assertSucceeds(pastorDb.collection("memberLookup").doc("believer_1").delete());
  await assertSucceeds(pastorDb.collection("prayerRequests").doc("pr_b1").delete());
  await assertSucceeds(pastorDb.collection("pastoralCareAlerts").doc("pca_b1").delete());
  await assertSucceeds(pastorDb.collection("churchCelebrations").doc("bday_believer_1").delete());
  await assertSucceeds(pastorDb.collection("users").doc("believer_1").delete());

  // Super Admin CAN suspend and permanently delete both BELIEVER and PASTOR
  await assertSucceeds(adminDb.collection("users").doc("pastor_2").update({ accountStatus: "SUSPENDED" }));
  await assertSucceeds(adminDb.collection("users").doc("pastor_2").delete());
  await assertSucceeds(adminDb.collection("users").doc("believer_2").delete());

  // Super Admin CANNOT delete self or another SUPER_ADMIN
  await assertFails(adminDb.collection("users").doc("admin_1").delete());
  await assertFails(adminDb.collection("users").doc("admin_2").delete());
});

test("Both Super Admin and Pastor can update church logoUrl with HTTPS Drive link, while Pastor cannot edit other church fields and unsafe URLs fail", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await db.collection("users").doc("admin_logo").set({
      uid: "admin_logo",
      displayName: "Super Admin",
      role: "SUPER_ADMIN",
      churchId: "church_main",
      accountStatus: "APPROVED"
    });
    await db.collection("users").doc("pastor_logo").set({
      uid: "pastor_logo",
      displayName: "Pastor John",
      role: "PASTOR",
      churchId: "church_main",
      accountStatus: "APPROVED"
    });
    await db.collection("users").doc("believer_logo").set({
      uid: "believer_logo",
      displayName: "Believer Sarah",
      role: "BELIEVER",
      churchId: "church_main",
      accountStatus: "APPROVED"
    });
    await db.collection("churches").doc("church_main").set({
      churchId: "church_main",
      name: "GRACE AG",
      defaultLanguage: "en",
      monthlyDuesAmount: 500,
      logoUrl: ""
    });
  });

  const adminDb = testEnv.authenticatedContext("admin_logo").firestore();
  const pastorDb = testEnv.authenticatedContext("pastor_logo").firestore();
  const believerDb = testEnv.authenticatedContext("believer_logo").firestore();

  const validDriveThumb = "https://drive.google.com/thumbnail?id=1AbCdEfGhIjKlMnOpQrStUvWxYz12345&sz=w1000";

  // Pastor can update ONLY logoUrl (and updatedAt) with valid HTTPS URL or empty string
  await assertSucceeds(
    pastorDb.collection("churches").doc("church_main").update({
      logoUrl: validDriveThumb
    })
  );
  await assertSucceeds(
    pastorDb.collection("churches").doc("church_main").update({
      logoUrl: ""
    })
  );

  // Pastor CANNOT modify non-logo fields on churches/{churchId}
  await assertFails(
    pastorDb.collection("churches").doc("church_main").update({
      logoUrl: validDriveThumb,
      name: "Hijacked Church"
    })
  );
  await assertFails(
    pastorDb.collection("churches").doc("church_main").update({
      monthlyDuesAmount: 9999
    })
  );

  // Believer CANNOT update logoUrl
  await assertFails(
    believerDb.collection("churches").doc("church_main").update({
      logoUrl: validDriveThumb
    })
  );

  // Super Admin can update logoUrl along with other fields
  await assertSucceeds(
    adminDb.collection("churches").doc("church_main").update({
      logoUrl: validDriveThumb,
      name: "GRACE AG"
    })
  );

  // Unsafe schemes or oversized URLs are rejected for BOTH Pastor and Super Admin
  await assertFails(
    pastorDb.collection("churches").doc("church_main").update({
      logoUrl: "javascript:alert(1)"
    })
  );
  await assertFails(
    adminDb.collection("churches").doc("church_main").update({
      logoUrl: "http://example.com/logo.png"
    })
  );
  await assertFails(
    adminDb.collection("churches").doc("church_main").update({
      logoUrl: "https://drive.google.com/" + "a".repeat(1005)
    })
  );
});

test("Believer can self-join a same-church family without hijacking Head, delete own empty solo family, and leave a family", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await db.collection("users").doc("head_sj").set({
      uid: "head_sj",
      displayName: "Joseph Head",
      role: "BELIEVER",
      churchId: "church_main",
      accountStatus: "APPROVED",
      familyId: "fam_head_sj"
    });
    await db.collection("users").doc("joiner_sj").set({
      uid: "joiner_sj",
      displayName: "Mary Spouse",
      role: "BELIEVER",
      churchId: "church_main",
      accountStatus: "APPROVED",
      familyId: "fam_joiner_sj"
    });
    await db.collection("users").doc("other_church_sj").set({
      uid: "other_church_sj",
      displayName: "Other Church User",
      role: "BELIEVER",
      churchId: "church_other",
      accountStatus: "APPROVED",
      familyId: ""
    });

    await db.collection("families").doc("fam_head_sj").set({
      familyId: "fam_head_sj",
      churchId: "church_main",
      familyName: "Joseph Family",
      headUid: "head_sj",
      headMemberId: "mem_head_sj",
      headName: "Joseph Head",
      dependentMembers: [],
      linkedMemberUids: ["head_sj"],
      sharedSubscriptionStatus: "PENDING"
    });

    await db.collection("families").doc("fam_joiner_sj").set({
      familyId: "fam_joiner_sj",
      churchId: "church_main",
      familyName: "Mary Family",
      headUid: "joiner_sj",
      headMemberId: "mem_joiner_sj",
      headName: "Mary Spouse",
      dependentMembers: [],
      linkedMemberUids: ["joiner_sj"],
      sharedSubscriptionStatus: "PENDING"
    });
  });

  const joinerDb = testEnv.authenticatedContext("joiner_sj").firestore();
  const otherChurchDb = testEnv.authenticatedContext("other_church_sj").firestore();
  const headDb = testEnv.authenticatedContext("head_sj").firestore();

  // Different-church believer CANNOT self-join church_main family
  await assertFails(
    otherChurchDb.collection("families").doc("fam_head_sj").update({
      linkedMemberUids: ["head_sj", "other_church_sj"],
      dependentMembers: [
        { id: "linked_other_church_sj", name: "Other Church User", relationship: "Other", linkedUid: "other_church_sj" }
      ]
    })
  );

  // Self-joiner CANNOT hijack headUid or change sharedSubscriptionStatus
  await assertFails(
    joinerDb.collection("families").doc("fam_head_sj").update({
      headUid: "joiner_sj",
      linkedMemberUids: ["head_sj", "joiner_sj"],
      dependentMembers: []
    })
  );
  await assertFails(
    joinerDb.collection("families").doc("fam_head_sj").update({
      sharedSubscriptionStatus: "PAID",
      linkedMemberUids: ["head_sj", "joiner_sj"]
    })
  );
  // Self-joiner CANNOT add someone else's UID
  await assertFails(
    joinerDb.collection("families").doc("fam_head_sj").update({
      linkedMemberUids: ["head_sj", "other_church_sj"]
    })
  );

  // Same-church believer CAN self-join by appending themselves to linkedMemberUids & dependentMembers
  await assertSucceeds(
    joinerDb.collection("families").doc("fam_head_sj").update({
      linkedMemberUids: ["head_sj", "joiner_sj"],
      dependentMembers: [
        { id: "linked_joiner_sj", name: "Mary Spouse", relationship: "Spouse", linkedUid: "joiner_sj" }
      ]
    })
  );

  // Now joiner_sj can read fam_head_sj and adopt fam_head_sj on their own user doc
  await assertSucceeds(joinerDb.collection("families").doc("fam_head_sj").get());
  await assertSucceeds(
    joinerDb.collection("users").doc("joiner_sj").update({
      familyId: "fam_head_sj"
    })
  );

  // Joiner CAN delete their own stale EMPTY solo family doc (fam_joiner_sj)
  await assertSucceeds(joinerDb.collection("families").doc("fam_joiner_sj").delete());

  // Head CANNOT delete fam_head_sj while another member is linked (2 linkedMemberUids)
  await assertFails(headDb.collection("families").doc("fam_head_sj").delete());

  // Joined non-head member CAN leave fam_head_sj and reset their own user familyId to ""
  await assertSucceeds(
    joinerDb.collection("families").doc("fam_head_sj").update({
      linkedMemberUids: ["head_sj"],
      dependentMembers: []
    })
  );
  await assertSucceeds(
    joinerDb.collection("users").doc("joiner_sj").update({
      familyId: ""
    })
  );
});

test("Multi-month subscriptions validate monthKey and rejectionReason, block believer amountDue tampering, and allow Pastor reject/waive", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await db.collection("users").doc("pastor_mm").set({
      uid: "pastor_mm",
      displayName: "Pastor Samuel",
      role: "PASTOR",
      churchId: "church_main",
      accountStatus: "APPROVED"
    });
    await db.collection("users").doc("member_mm").set({
      uid: "member_mm",
      displayName: "Hannah Paul",
      role: "BELIEVER",
      churchId: "church_main",
      accountStatus: "APPROVED",
      familyId: "fam_member_mm"
    });
  });

  const pastorDb = testEnv.authenticatedContext("pastor_mm").firestore();
  const memberDb = testEnv.authenticatedContext("member_mm").firestore();

  const novSubId = "sub_fam_member_mm_2026_11";
  const decSubId = "sub_fam_member_mm_2026_12";

  // Pastor generates bills with monthKey and rejectionReason fields
  await assertSucceeds(
    pastorDb.collection("subscriptions").doc(novSubId).set({
      subscriptionId: novSubId,
      churchId: "church_main",
      uid: "member_mm",
      familyId: "fam_member_mm",
      monthKey: "2026_11",
      monthYear: "November 2026",
      amountDue: 500,
      amountPaid: 0,
      status: "PENDING",
      dueDate: "10 Nov 2026",
      rejectionReason: ""
    })
  );
  await assertSucceeds(
    pastorDb.collection("subscriptions").doc(decSubId).set({
      subscriptionId: decSubId,
      churchId: "church_main",
      uid: "member_mm",
      familyId: "fam_member_mm",
      monthKey: "2026_12",
      monthYear: "December 2026",
      amountDue: 500,
      amountPaid: 0,
      status: "PENDING",
      dueDate: "10 Dec 2026",
      rejectionReason: ""
    })
  );

  // Believer CANNOT tamper with amountDue during payment submission
  await assertFails(
    memberDb.collection("subscriptions").doc(novSubId).update({
      amountDue: 1,
      status: "PENDING_VERIFICATION",
      amountPaid: 0
    })
  );

  // Oversized rejectionReason is blocked by schema rules
  await assertFails(
    pastorDb.collection("subscriptions").doc(novSubId).update({
      rejectionReason: "R".repeat(320)
    })
  );

  // Member submits overdue November payment proof; Pastor rejects with reason; Pastor waives December
  await assertSucceeds(
    memberDb.collection("subscriptions").doc(novSubId).update({
      status: "PENDING_VERIFICATION",
      amountPaid: 0,
      transactionReference: "UTR12345678",
      receiptNumber: "REQ-SUB-202611-0001",
      rejectionReason: ""
    })
  );
  await assertSucceeds(
    pastorDb.collection("subscriptions").doc(novSubId).update({
      status: "PENDING",
      amountPaid: 0,
      transactionReference: "",
      receiptNumber: "",
      rejectionReason: "UTR not matched on bank statement"
    })
  );
  await assertSucceeds(
    pastorDb.collection("subscriptions").doc(decSubId).update({
      status: "WAIVED",
      amountPaid: 0,
      paymentMethod: "WAIVED",
      rejectionReason: ""
    })
  );
});

test("Announcements and Events support hybrid image attachments, validate URL/size, allow image-only delete by Pastor/Admin, and block Believer edits", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await db.collection("users").doc("admin_img").set({
      uid: "admin_img",
      displayName: "Super Admin",
      role: "SUPER_ADMIN",
      churchId: "church_main",
      accountStatus: "APPROVED"
    });
    await db.collection("users").doc("pastor_img").set({
      uid: "pastor_img",
      displayName: "Pastor Thomas",
      role: "PASTOR",
      churchId: "church_main",
      accountStatus: "APPROVED"
    });
    await db.collection("users").doc("believer_img").set({
      uid: "believer_img",
      displayName: "Sister Ruth",
      role: "BELIEVER",
      churchId: "church_main",
      accountStatus: "APPROVED"
    });
  });

  const adminDb = testEnv.authenticatedContext("admin_img").firestore();
  const pastorDb = testEnv.authenticatedContext("pastor_img").firestore();
  const believerDb = testEnv.authenticatedContext("believer_img").firestore();

  const validDataUri = "data:image/jpeg;base64," + "A".repeat(180000);
  const validDriveUrl = "https://drive.google.com/thumbnail?id=1AbCdEfGhIjKlMnOpQrStUvWxYz12345&sz=w1600";
  const oversizedDataUri = "data:image/jpeg;base64," + "A".repeat(265000);

  // Pastor can publish announcement with compressed uploaded image; Super Admin can publish event with Drive link
  await assertSucceeds(
    pastorDb.collection("announcements").doc("ann_img_1").set({
      announcementId: "ann_img_1",
      churchId: "church_main",
      titleEnglish: "Fasting Prayer Poster",
      titleTamil: "உபவாச ஜெபம்",
      bodyEnglish: "Join us Friday 6 PM",
      category: "FASTING_PRAYER",
      imageUrl: validDataUri,
      createdAtMillis: 1730000000000
    })
  );
  await assertSucceeds(
    adminDb.collection("events").doc("evt_img_1").set({
      eventId: "evt_img_1",
      churchId: "church_main",
      titleEnglish: "Youth Revival Camp",
      eventDate: "Saturday, 20 Dec 2026",
      capacity: 150,
      registeredCount: 0,
      attendeeIds: [],
      category: "YOUTH_EVENT",
      imageUrl: validDriveUrl,
      createdAtMillis: 1730000000000
    })
  );

  // Reject unsafe schemes (javascript:, http://, SVG data URI) and oversized payloads (>260,000 chars)
  await assertFails(
    pastorDb.collection("announcements").doc("ann_bad_js").set({
      announcementId: "ann_bad_js",
      churchId: "church_main",
      titleEnglish: "Bad JS",
      imageUrl: "javascript:alert(1)"
    })
  );
  await assertFails(
    pastorDb.collection("announcements").doc("ann_bad_http").set({
      announcementId: "ann_bad_http",
      churchId: "church_main",
      titleEnglish: "Bad HTTP",
      imageUrl: "http://example.com/poster.jpg"
    })
  );
  await assertFails(
    pastorDb.collection("announcements").doc("ann_bad_svg").set({
      announcementId: "ann_bad_svg",
      churchId: "church_main",
      titleEnglish: "Bad SVG",
      imageUrl: "data:image/svg+xml;base64,PHN2Zz48L3N2Zz4="
    })
  );
  await assertFails(
    pastorDb.collection("announcements").doc("ann_too_big").set({
      announcementId: "ann_too_big",
      churchId: "church_main",
      titleEnglish: "Too Big",
      imageUrl: oversizedDataUri
    })
  );
  await assertFails(
    adminDb.collection("events").doc("evt_too_big").set({
      eventId: "evt_too_big",
      churchId: "church_main",
      titleEnglish: "Too Big Event",
      eventDate: "20 Dec 2026",
      imageUrl: oversizedDataUri
    })
  );

  // Believer can read both and RSVP to the event with imageUrl, but CANNOT modify imageUrl or delete either post
  await assertSucceeds(believerDb.collection("announcements").doc("ann_img_1").get());
  await assertSucceeds(believerDb.collection("events").doc("evt_img_1").get());
  await assertSucceeds(
    believerDb.collection("events").doc("evt_img_1").update({
      attendeeIds: ["believer_img"],
      registeredCount: 1
    })
  );
  await assertFails(
    believerDb.collection("announcements").doc("ann_img_1").update({
      imageUrl: ""
    })
  );
  await assertFails(
    believerDb.collection("events").doc("evt_img_1").update({
      imageUrl: ""
    })
  );
  await assertFails(believerDb.collection("announcements").doc("ann_img_1").delete());
  await assertFails(believerDb.collection("events").doc("evt_img_1").delete());

  // Pastor & Super Admin can remove image only (reclaiming storage) while keeping post & RSVPs, then delete post
  await assertSucceeds(
    adminDb.collection("announcements").doc("ann_img_1").update({
      imageUrl: ""
    })
  );
  await assertSucceeds(
    pastorDb.collection("events").doc("evt_img_1").update({
      imageUrl: ""
    })
  );
  await assertSucceeds(adminDb.collection("announcements").doc("ann_img_1").delete());
  await assertSucceeds(pastorDb.collection("events").doc("evt_img_1").delete());
});

test("New believer sign-up checks own non-existent pastorInvites cleanly, completes full registration, and can re-apply or join existing family", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await db.collection("churches").doc("church_main").set({
      churchId: "church_main",
      name: "GRACE AG",
      defaultLanguage: "en",
      adminUid: "existing_admin_uid"
    });
    await db.collection("pastorInvites").doc("email_other.pastor@church.org").set({
      inviteId: "email_other.pastor@church.org",
      churchId: "church_main",
      displayName: "Pastor Other",
      emailLower: "other.pastor@church.org",
      role: "PASTOR",
      accountStatus: "APPROVED"
    });
    await db.collection("users").doc("head_signup_fam").set({
      uid: "head_signup_fam",
      displayName: "Bro. Thomas",
      role: "BELIEVER",
      churchId: "church_main",
      accountStatus: "APPROVED",
      familyId: "fam_head_signup_fam"
    });
    await db.collection("families").doc("fam_head_signup_fam").set({
      familyId: "fam_head_signup_fam",
      churchId: "church_main",
      familyName: "Thomas Family",
      headUid: "head_signup_fam",
      headMemberId: "mem_head_signup_fam",
      headName: "Bro. Thomas",
      dependentMembers: [],
      linkedMemberUids: ["head_signup_fam"],
      sharedSubscriptionStatus: "PENDING"
    });
  });

  const newBelieverDb = testEnv.authenticatedContext("brand_new_uid", {
    email: "New.Believer@example.com"
  }).firestore();

  // 1. Initial sign-up checks: non-existent users doc, own non-existent pastorInvites doc, and church doc all succeed
  await assertSucceeds(newBelieverDb.collection("churches").doc("church_main").get());
  await assertSucceeds(newBelieverDb.collection("users").doc("brand_new_uid").get());
  await assertSucceeds(newBelieverDb.collection("pastorInvites").doc("email_new.believer@example.com").get());
  await assertSucceeds(newBelieverDb.collection("membershipApplications").doc("brand_new_uid").get());

  // Cannot probe or list someone else's pastor invite
  await assertFails(newBelieverDb.collection("pastorInvites").doc("email_other.pastor@church.org").get());
  await assertFails(newBelieverDb.collection("pastorInvites").get());

  // 2. Create initial BELIEVER/PENDING user profile
  await assertSucceeds(
    newBelieverDb.collection("users").doc("brand_new_uid").set({
      uid: "brand_new_uid",
      displayName: "New Believer",
      email: "New.Believer@example.com",
      phoneNumber: "",
      role: "BELIEVER",
      churchId: "church_main",
      accountStatus: "PENDING",
      familyId: "fam_brand_new_uid",
      photoUrl: "",
      profileCompleted: false
    })
  );

  // 3. Complete believer registration writes (user update, application, believer record, family, celebration)
  await assertSucceeds(
    newBelieverDb.collection("users").doc("brand_new_uid").set({
      uid: "brand_new_uid",
      displayName: "Sister Grace",
      phoneNumber: "9876543210",
      email: "New.Believer@example.com",
      role: "BELIEVER",
      churchId: "church_main",
      accountStatus: "PENDING",
      membershipId: "GAG-2026-0099",
      familyId: "fam_brand_new_uid",
      profileCompleted: true
    }, { merge: true })
  );
  await assertSucceeds(
    newBelieverDb.collection("membershipApplications").doc("brand_new_uid").set({
      applicationId: "brand_new_uid",
      uid: "brand_new_uid",
      churchId: "church_main",
      fullName: "Sister Grace",
      phoneNumber: "9876543210",
      status: "PENDING"
    }, { merge: true })
  );
  await assertSucceeds(
    newBelieverDb.collection("believers").doc("mem_brand_new_uid").set({
      memberId: "mem_brand_new_uid",
      uid: "brand_new_uid",
      churchId: "church_main",
      membershipId: "GAG-2026-0099",
      fullName: "Sister Grace",
      familyId: "fam_brand_new_uid",
      familyRole: "FAMILY_HEAD"
    }, { merge: true })
  );
  await assertSucceeds(
    newBelieverDb.collection("families").doc("fam_brand_new_uid").set({
      familyId: "fam_brand_new_uid",
      churchId: "church_main",
      familyName: "Sister Grace Family",
      headUid: "brand_new_uid",
      headMemberId: "mem_brand_new_uid",
      headName: "Sister Grace",
      dependentMembers: [],
      linkedMemberUids: ["brand_new_uid"],
      sharedSubscriptionStatus: "PENDING"
    }, { merge: true })
  );

  // 4. Joining an existing family: add self to target family FIRST, then adopt familyId on /users/{uid}
  await assertSucceeds(
    newBelieverDb.collection("families").doc("fam_head_signup_fam").update({
      linkedMemberUids: ["head_signup_fam", "brand_new_uid"],
      dependentMembers: [
        {
          id: "linked_brand_new_uid",
          name: "Sister Grace",
          relationship: "Spouse",
          linkedUid: "brand_new_uid"
        }
      ],
      updatedAt: "2026-12-05T00:00:00Z"
    })
  );
  await assertSucceeds(
    newBelieverDb.collection("users").doc("brand_new_uid").update({
      familyId: "fam_head_signup_fam"
    })
  );

  // 5. Rejected believer can re-submit their membershipApplication as PENDING, but cannot self-approve
  await testEnv.withSecurityRulesDisabled(async (context) => {
    await context.firestore().collection("membershipApplications").doc("brand_new_uid").update({
      status: "REJECTED"
    });
  });
  await assertFails(
    newBelieverDb.collection("membershipApplications").doc("brand_new_uid").update({
      status: "APPROVED"
    })
  );
  await assertSucceeds(
    newBelieverDb.collection("membershipApplications").doc("brand_new_uid").update({
      fullName: "Sister Grace Updated",
      status: "PENDING"
    })
  );
});

test("Deleted accounts tombstones allow Admin/Pastor creation, owner check/cleanup, and block cross-user probing or spoofing", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await db.collection("users").doc("admin_del").set({
      uid: "admin_del",
      displayName: "Super Admin",
      role: "SUPER_ADMIN",
      churchId: "church_main",
      accountStatus: "APPROVED"
    });
    await db.collection("users").doc("pastor_del").set({
      uid: "pastor_del",
      displayName: "Pastor Thomas",
      role: "PASTOR",
      churchId: "church_main",
      accountStatus: "APPROVED"
    });
    await db.collection("users").doc("target_del").set({
      uid: "target_del",
      displayName: "Deleted Believer",
      role: "BELIEVER",
      churchId: "church_main",
      accountStatus: "APPROVED"
    });
    await db.collection("users").doc("other_del").set({
      uid: "other_del",
      displayName: "Other Believer",
      role: "BELIEVER",
      churchId: "church_main",
      accountStatus: "APPROVED"
    });
  });

  const adminDb = testEnv.authenticatedContext("admin_del").firestore();
  const pastorDb = testEnv.authenticatedContext("pastor_del").firestore();
  const targetDb = testEnv.authenticatedContext("target_del").firestore();
  const otherDb = testEnv.authenticatedContext("other_del").firestore();

  // Normal believer can check their own non-existent deletedAccounts doc cleanly (exists=false)
  await assertSucceeds(targetDb.collection("deletedAccounts").doc("target_del").get());

  // Regular believer cannot forge or read another user's tombstone
  await assertFails(
    otherDb.collection("deletedAccounts").doc("target_del").set({
      uid: "target_del",
      churchId: "church_main"
    })
  );

  // Pastor/Admin can create tombstone and delete /users/{uid}
  await assertSucceeds(
    pastorDb.collection("deletedAccounts").doc("target_del").set({
      uid: "target_del",
      churchId: "church_main",
      deletedByUid: "pastor_del"
    })
  );
  await assertSucceeds(adminDb.collection("users").doc("target_del").delete());

  // Deleted user can read own tombstone (to trigger forced logout); another believer cannot read or list tombstones
  await assertSucceeds(targetDb.collection("deletedAccounts").doc("target_del").get());
  await assertFails(otherDb.collection("deletedAccounts").doc("target_del").get());
  await assertFails(otherDb.collection("deletedAccounts").get());

  // Deleted user can clear their own tombstone upon explicit fresh Sign Up
  await assertSucceeds(targetDb.collection("deletedAccounts").doc("target_del").delete());
});

