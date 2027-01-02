/* CampusFind Website Frontend — Pure Vanilla JS + Session Auth + Core Java REST API */

const CATEGORY_SVGS = {
  ELECTRONICS: `<svg width="30" height="30" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9"><rect x="2" y="4" width="20" height="13" rx="2"/><path d="M8 21h8M12 17v4"/></svg>`,
  BOOKS: `<svg width="30" height="30" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9"><path d="M4 19.5A2.5 2.5 0 0 1 6.5 17H20"/><path d="M6.5 2H20v20H6.5A2.5 2.5 0 0 1 4 19.5v-15A2.5 2.5 0 0 1 6.5 2z"/></svg>`,
  ID_CARDS: `<svg width="30" height="30" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9"><rect x="2" y="5" width="20" height="14" rx="2"/><circle cx="8" cy="12" r="2"/><path d="M13 10h5M13 14h4"/></svg>`,
  KEYS: `<svg width="30" height="30" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9"><circle cx="7.5" cy="15.5" r="4.5"/><path d="m10.85 12.15 9.15-9.15M18 5l3 3M15 8l2 2"/></svg>`,
  BOTTLES_BAGS: `<svg width="30" height="30" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9"><path d="M6 8h12l1 13H5L6 8z"/><path d="M9 8V6a3 3 0 0 1 6 0v2"/></svg>`,
  STATIONERY: `<svg width="30" height="30" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9"><rect x="4" y="2" width="16" height="20" rx="2"/><path d="M8 6h8M8 11h2M14 11h2M8 15h2M14 15h2M8 19h8"/></svg>`,
  CLOTHING: `<svg width="30" height="30" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9"><path d="M6 4 2 8l3 3 2-1v10h10V10l2 1 3-3-4-4-3 2H9L6 4z"/></svg>`,
  ACCESSORIES: `<svg width="30" height="30" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9"><circle cx="6.5" cy="14.5" r="3.5"/><circle cx="17.5" cy="14.5" r="3.5"/><path d="M10 14.5h4M3 14.5V10a3 3 0 0 1 2-2.8M21 14.5V10a3 3 0 0 0-2-2.8"/></svg>`,
  OTHER: `<svg width="30" height="30" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9"><path d="M21 8a2 2 0 0 0-1-1.73l-7-4a2 2 0 0 0-2 0l-7 4A2 2 0 0 0 3 8v8a2 2 0 0 0 1 1.73l7 4a2 2 0 0 0 2 0l7-4A2 2 0 0 0 21 16Z"/><path d="m3.3 7 8.7 5 8.7-5M12 22V12"/></svg>`
};

clearLegacyToken();
let currentUser = null;
let meta = { categories: [], locations: [], statuses: [] };
let verifiedRegEmail = "";
let regIdCardDataUrl = "";
let reportImageDataUrl = "";
let proofImageDataUrl = "";
let activeDetailItemId = null;
let editingItemId = null;
let profileIdCardDataUrl = "";

document.addEventListener("DOMContentLoaded", async () => {
  bindEvents();
  // Public and signed-in counters can share the first request.
  const stats = apiFetch("/api/stats");
  const initialization = await Promise.allSettled([loadMeta(), loadPublicStats(stats), restoreSession(stats)]);
  if (initialization[0].status === "rejected") {
    console.error("CampusFind options could not be loaded.", initialization[0].reason);
    showToast("Some campus options could not be loaded. Please reload.", "error");
  }

});

function bindEvents() {
  document.getElementById("btnCompleteRegister").textContent = "Complete registration";
  document.getElementById("itemsGrid").insertAdjacentHTML("afterend",
    '<nav id="pages" class="claim-actions" style="margin-top:16px" aria-label="Item pages"></nav>');
  document.getElementById("profileBanner").insertAdjacentHTML("afterend",
    '<details class="panel-box" style="margin-bottom:16px"><summary id="inboxLabel">Notifications</summary><div id="inbox" class="stack-list"></div></details>');
  bindDirectory();
  bindCenter();
  bindActivityLog();
  document.getElementById("backToTop").addEventListener("click", () => {
    document.getElementById("brandHomeLink").focus({preventScroll:true});
    window.scrollTo({top:0, left:0, behavior:matchMedia("(prefers-reduced-motion: reduce)").matches ? "instant" : "smooth"});
  });
  document.getElementById("regPending").addEventListener("change", syncRollField);
  // Brand home
  document.getElementById("brandHomeLink").addEventListener("click", (e) => {
    if (currentUser) { e.preventDefault(); switchTab("browse"); }
  });

  // Open Login / Register modals
  document.getElementById("btnOpenLogin").addEventListener("click", () => openAuthModal("login"));
  document.getElementById("btnHeroLogin").addEventListener("click", () => openAuthModal("login"));
  document.getElementById("btnOpenRegister").addEventListener("click", () => openAuthModal("register"));
  document.getElementById("btnHeroRegister").addEventListener("click", () => openAuthModal("register"));

  // Auth mode tabs
  document.querySelectorAll(".auth-tab").forEach(btn => {
    btn.addEventListener("click", () => setAuthMode(btn.dataset.authMode));
  });

  document.getElementById("forgotPassword").addEventListener("click", () => {
    showEmailAccess("forgot");
    document.getElementById("recoveryEmail").value = document.getElementById("loginEmail").value;
    document.getElementById("loginPassword").value = "";
  });
  document.getElementById("backToLogin").addEventListener("click", () => setAuthMode("login"));
  document.getElementById("emailAccess").addEventListener("submit", submitEmailAccess);
  document.addEventListener("click", (event) => {
    const button = event.target.closest?.("[data-action]");
    if (!button) return;
    const id = button.dataset.id;
    const box = button.closest(".claim-box");
    switch (button.dataset.action) {
      case "page":
        loadItems(Number(button.dataset.page)).then(() => document.getElementById("itemsGrid").scrollIntoView()).catch(e => showToast(e.message, "error"));
        break;
      case "read": markNotificationsRead(); break;
      case "reply": submitEvidence(button, box, id); break;
      case "close-lost": closeRecovered(button, box, id); break;
      case "open-item": openDetailModal(id); break;
      case "review-student": reviewStudentIdentity(button); break;
      case "resolve-abuse": window.resolveAbuseReport(button); break;
      case "review-claim": window.reviewClaim(id, button.dataset.approve === "true", box); break;
      case "request-claim-info": window.requestClaimInfo(id, box); break;
      case "confirm-handover": window.confirmHandover(id, box); break;
    }
  });

  // Login submit
  document.getElementById("loginForm").addEventListener("submit", async (e) => {
    e.preventDefault();
    await performLogin(
      document.getElementById("loginEmail").value.trim(),
      document.getElementById("loginPassword").value
    );
  });

  // Register Step 1: Send OTP & Verify OTP
  document.getElementById("btnSendOtp").addEventListener("click", sendOtp);
  document.getElementById("btnVerifyOtp").addEventListener("click", verifyOtp);
  document.getElementById("regIdCard").addEventListener("change", async (e) => {
    const f = e.target.files[0];
    if (!f) { regIdCardDataUrl = ""; return; }
    try { regIdCardDataUrl = await readFileAsDataUrl(f); }
    catch (err) { showToast(err.message, "error"); e.target.value = ""; }
  });
  document.getElementById("registerForm").addEventListener("submit", completeRegistration);

  // Logout
  document.getElementById("btnLogout").addEventListener("click", logout);

  document.getElementById("profileForm").addEventListener("submit", saveProfile);
  document.getElementById("profileIdCard").addEventListener("change", async (e) => {
    const file = e.target.files[0];
    if (!file) { profileIdCardDataUrl = ""; return; }
    try { profileIdCardDataUrl = await readFileAsDataUrl(file); }
    catch (err) { showToast(err.message, "error"); e.target.value = ""; }
  });

  // Close modals
  document.querySelectorAll("[data-close]").forEach(el => {
    el.addEventListener("click", () => closeModal(el.dataset.close));
  });

  // Dashboard tabs
  document.querySelectorAll(".tab").forEach(btn => {
    btn.addEventListener("click", () => switchTab(btn.dataset.tab));
    btn.addEventListener("keydown", event => {
      const tabs = [...document.querySelectorAll(".tab:not(.hidden)")];
      const index = tabs.indexOf(btn);
      const targets = {ArrowLeft:(index + tabs.length - 1) % tabs.length,
        ArrowRight:(index + 1) % tabs.length, Home:0, End:tabs.length - 1};
      const next = tabs[targets[event.key]];
      if (!next) return;
      event.preventDefault();
      next.focus();
      next.click();
    });
  });

  // Report buttons
  document.getElementById("btnReportLost").addEventListener("click", () => openReportModal("LOST"));
  document.getElementById("btnReportFound").addEventListener("click", () => openReportModal("FOUND"));
  document.getElementById("reportForm").addEventListener("submit", submitReport);

  document.getElementById("reportImage").addEventListener("change", async (e) => {
    const file = e.target.files[0];
    const preview = document.getElementById("reportImagePreview");
    if (!file) { reportImageDataUrl = ""; preview.classList.add("hidden"); preview.innerHTML = ""; return; }
    try {
      reportImageDataUrl = await readFileAsDataUrl(file);
      preview.innerHTML = `<img src="${reportImageDataUrl}" alt="Item preview" />`;
      preview.classList.remove("hidden");
    } catch (err) { showToast(err.message, "error"); e.target.value = ""; }
  });

  const toggle = document.getElementById("moreFilters");
  toggle.addEventListener("click", () => {
    const hidden = document.getElementById("extraFilters").classList.toggle("hidden");
    toggle.setAttribute("aria-expanded", String(!hidden));
  });
  document.querySelectorAll("[data-kind]").forEach(button => {
    button.addEventListener("click", () => {
      reportFilter = button.dataset.kind;
      loadItems().catch(e => showToast(e.message, "error"));
    });
  });

  // Filters
  ["searchInput", "filterStatus", "filterCategory", "filterLocation"].forEach(id => {
    const el = document.getElementById(id);
    if (id === "searchInput") {
      let searchTimer;
      el.addEventListener("input", () => {
        clearTimeout(searchTimer);
        searchTimer = setTimeout(() => { if (currentUser) loadItems(); }, 250);
      });
    } else el.addEventListener("change", () => loadItems());
  });
  document.getElementById("btnClearFilters").addEventListener("click", () => {
    document.getElementById("searchInput").value = "";
    reportFilter = "ALL";
    document.getElementById("filterStatus").value = "ALL";
    document.getElementById("filterCategory").value = "ALL";
    document.getElementById("filterLocation").value = "ALL";
    loadItems();
  });
}

// ---------- API Helper ----------
async function apiFetch(url, options = {}) {
  const headers = { "Content-Type": "application/json", ...(options.headers || {}) };
  const res = await fetch(url, { ...options, headers });
  const data = await res.json().catch(() => ({}));
  if (!res.ok) {
    if (res.status === 401 && currentUser && url !== "/api/auth/me") {
      clearSession();
      renderAuthState();
    }
    const error = new Error(data.error || `Request failed (${res.status})`);
    error.status = res.status;
    if (res.status === 409 && data.duplicateId) {
      error.duplicateId = data.duplicateId;
      error.exact = data.exact;
    }
    throw error;
  }
  return data;
}

// ---------- Session & Auth ----------
async function restoreSession(stats) {
  let user;
  try {
    ({ user } = await apiFetch("/api/auth/me"));
  } catch (error) {
    if (currentUser) return;
    clearSession();
    renderAuthState();
    if (error.status !== 401) {
      console.error("CampusFind session could not be restored.", error);
      showToast("Your session could not be checked. Please sign in again.", "error");
    }
    return;
  }

  if (currentUser) return;
  currentUser = user;
  renderAuthState();
  await refreshDashboard(stats);
}

function renderAuthState() {
  const loggedIn = Boolean(currentUser);
  directoryControl("idAlert").classList.toggle("hidden", currentUser?.identityStatus !== "REJECTED");
  const isAdmin = loggedIn && currentUser.role === "ADMIN";
  document.getElementById("guestNav").classList.toggle("hidden", loggedIn);
  document.getElementById("authNav").classList.toggle("hidden", !loggedIn);
  document.getElementById("landingView").classList.toggle("hidden", loggedIn);
  document.getElementById("appView").classList.toggle("hidden", !loggedIn);
  document.getElementById("tabBtnAdmin").classList.toggle("hidden", !isAdmin);

  document.getElementById("tabBtnUsers").classList.toggle("hidden", !isAdmin);
  const limited = isAdmin && !currentUser.canManageUsers;
  const filter = directoryControl("accountFilter");
  for (const option of filter.options) {
    option.disabled = option.hidden = limited && !["ID_REVIEW", "VERIFIED"].includes(option.value);
  }
  if (limited && filter.selectedOptions[0]?.disabled) filter.value = "ID_REVIEW";
  directoryControl("accountSearch").setAttribute("aria-label", limited
    ? "Search by name, roll number or department" : "Search name, email, roll number or department");
  document.querySelector("#tab-users h2").textContent = limited ? "Student verification" : "User management";
  document.querySelector("#tab-users .section-intro p").textContent = limited
    ? "Open a student to check their college ID. Choose Verified students to undo a mistake. Only the Super Admin can approve without an ID or change admin roles."
    : "Search by name, email, roll number or department. Select a person to review verification and admin access.";
  document.getElementById("tabBtnLog").classList.toggle("hidden", !currentUser?.canManageUsers);
  if (!currentUser?.canManageUsers) {
    logRequest++;
    directoryControl("logList").replaceChildren();
    directoryControl("logQuery").value = "";
    directoryControl("logCount").textContent = "";
    if (document.querySelector("#tab-log.active")) switchTab("browse");
  }
  if (!isAdmin) {
    directoryPage = 1;
    directoryRequest++;
    clearTimeout(directoryTimer);
    document.getElementById("accountSearch").value = "";
    document.getElementById("accountFilter").value = "ALL";
    document.getElementById("adminStudentsList").replaceChildren();
    document.getElementById("userCount").textContent = "";
    if (document.querySelector("#tab-users.active")) switchTab("browse");
    adminRequest++;
    center.claims = [];
    center.flags = [];
    center.queue = "claims";
    resetCases();
    document.getElementById("adminClaimsList").replaceChildren();
    document.getElementById("adminAbuseList").replaceChildren();
    if (document.getElementById("tab-admin").classList.contains("active")) {
      switchTab("browse");
    }
  }

  if (loggedIn) {
    document.getElementById("userPill").title = currentUser.identityStatusLabel || "Student";
    document.getElementById("userAvatar").textContent = (currentUser.fullName || "S").charAt(0).toUpperCase();
    document.getElementById("userDisplayName").textContent = currentUser.fullName;
    document.getElementById("userDisplayRoll").textContent = currentUser.role === "ADMIN" ? (currentUser.canManageUsers ? "SUPER ADMIN" : "ADMIN") : currentUser.rollNo || "Roll pending";
  }
}

function openAuthModal(mode) {
  setAuthMode(mode);
  openModal("authModal");
}

let challengeId = "", accessStage = "", signupChallenge = "", registrationProof = "";
let authView = 0;
let accessEmail = "";
const resendTimers = new WeakMap();

function countdown(button, seconds, label) {
  clearInterval(resendTimers.get(button));
  const end = Date.now() + seconds * 1000;
  const tick = () => {
    const remaining = Math.ceil((end - Date.now()) / 1000);
    button.disabled = remaining > 0;
    button.textContent = remaining > 0 ? "Resend in " + remaining + "s" : label;
    if (remaining <= 0) clearInterval(resendTimers.get(button));
  };
  if (seconds > 0) resendTimers.set(button, setInterval(tick, 1000));
  tick();
}

async function resendAccess() {
  const view = authView;
  const button = document.getElementById("resendAccess");
  const submit = document.getElementById("accessSubmit");
  if (button.disabled || submit.disabled) return;
  button.disabled = submit.disabled = true;
  button.textContent = "Sending…";
  try {
    const result = accessStage === "login"
      ? await authPost("resend-login", {challenge:challengeId})
      : await authPost("forgot-password", {email:accessEmail});
    if (view !== authView) return;
    challengeId = result.challenge;
    const input = document.getElementById("accessCode");
    input.value = "";
    input.focus();
    countdown(button, result.retryAfter, "Resend email");
    showToast("Check your inbox and spam folder for the latest email.", "success");
  } catch (error) {
    if (view === authView) {
      countdown(button, 0, "Resend email");
      showToast(error.message, "error");
    }
  } finally {
    if (view === authView) submit.disabled = false;
  }
}

function setAuthMode(mode) {
  authView++;
  challengeId = accessStage = "";
  document.getElementById("emailAccess").reset();
  document.getElementById("emailAccess").classList.add("hidden");
  document.getElementById("loginPassword").value = "";
  resetRegisterUi();
  document.querySelectorAll(".auth-tab").forEach(b => b.classList.toggle("active", b.dataset.authMode === mode));
  document.getElementById("loginForm").classList.toggle("hidden", mode !== "login");
  document.getElementById("registerFlow").classList.toggle("hidden", mode !== "register");
  document.getElementById("authModalTitle").textContent = mode === "login"
    ? "Sign in to CampusFind"
    : "Create Student Account";
}

function showEmailAccess(stage, id = "", email = "", delay = 30) {
  accessEmail = email;
  let resend = document.getElementById("resendAccess");
  if (!resend) {
    resend = document.createElement("button");
    resend.type = "button";
    resend.id = "resendAccess";
    resend.className = "btn btn-ghost btn-block";
    resend.addEventListener("click", resendAccess);
    document.getElementById("backToLogin").before(resend);
  }
  resend.classList.toggle("hidden", stage === "forgot");
  countdown(resend, stage === "forgot" ? 0 : delay, "Resend email");
  document.getElementById("accessSubmit").disabled = false;
  authView++;
  challengeId = id;
  accessStage = stage;
  const forgot = stage === "forgot", reset = stage === "reset";
  const form = document.getElementById("emailAccess");
  form.reset();
  document.getElementById("loginForm").classList.add("hidden");
  form.classList.remove("hidden");
  for (const [group, visible] of [["recoveryAddress", forgot], ["accessCodeGroup", !forgot], ["newPasswordGroup", reset]]) {
    const el = document.getElementById(group);
    el.hidden = !visible;
    el.querySelectorAll("input").forEach(input => input.disabled = !visible);
  }
  document.getElementById("authModalTitle").textContent = forgot ? "Forgot password?" : reset ? "Reset password" : "Verify sign-in";
  document.getElementById("accessHint").textContent = forgot
    ? "Use the email you registered with. If you never finished Student Details, choose New Student."
    : "Check " + email + " (including Spam) for " + (reset ? "a reset code or account instructions." : "your sign-in code.")
      + " Use the latest code within 10 minutes.";
  document.getElementById("accessSubmit").textContent = forgot ? "Send reset code" : reset ? "Save new password" : "Verify and sign in";
  document.getElementById(forgot ? "recoveryEmail" : "accessCode").focus();
}

async function authPost(route, data) {
  return apiFetch("/api/auth/" + route, {method:"POST", body:JSON.stringify(data)});
}

async function performLogin(email, password) {
  const btn = document.getElementById("btnLoginSubmit");
  const view = authView;
  btn.disabled = true;
  try {
    btn.textContent = "Checking sign-in…";
    const res = await authPost("login", {email, password});
    if (view !== authView) return;
    document.getElementById("loginPassword").value = "";
    showEmailAccess("login", res.challenge, email, res.retryAfter);
  } catch (err) {
    showToast(err.message, "error");
  } finally {
    btn.disabled = false;
    btn.textContent = "Sign In";
  }
}

async function submitEmailAccess(event) {
  event.preventDefault();
  const btn = document.getElementById("accessSubmit");
  const view = authView;
  btn.disabled = true;
  try {
    btn.textContent = accessStage === "forgot" ? "Sending email…" : "Verifying…";
    if (accessStage === "forgot") {
      const email = document.getElementById("recoveryEmail").value.trim();
      const res = await authPost("forgot-password", {email});
      if (view !== authView) return;
      document.getElementById("loginEmail").value = email;
      showEmailAccess("reset", res.challenge, email, res.retryAfter);
      return;
    }
    const data = {challenge:challengeId, code:document.getElementById("accessCode").value.trim()};
    if (accessStage === "reset") {
      data.password = document.getElementById("newPassword").value;
      if (data.password !== document.getElementById("repeatPassword").value)
        throw new Error("Passwords do not match.");
      const res = await authPost("reset-password", data);
      setAuthMode("login");
      showToast(res.message, "success");
      return;
    }
    const res = await authPost("verify-login", data);
    currentUser = res.user;
    setAuthMode("login");
    closeModal("authModal");
    renderAuthState();
    showToast(res.message, "success");
    switchTab("browse");
    await refreshViews();
  } catch (err) {
    showToast(err.message, "error");
  } finally {
    if (view === authView) {
      btn.disabled = false;
      btn.textContent = accessStage === "forgot" ? "Send reset code" : accessStage === "reset" ? "Save new password" : "Verify and sign in";
    }
  }
}

async function sendOtp() {
  const email = document.getElementById("regEmail").value.trim();
  if (!email) { showToast("Enter your email address first.", "error"); return; }
  const btn = document.getElementById("btnSendOtp");
  const view = authView;
  btn.textContent = "Sending…";
  btn.disabled = true;
  try {
    const res = await apiFetch("/api/auth/send-otp", {
      method: "POST",
      body: JSON.stringify({ email })
    });
    if (view !== authView) return;
    countdown(btn, res.retryAfter, "Resend code");
    const banner = document.getElementById("otpBanner");
    signupChallenge = res.challenge;
    banner.textContent = "Check " + email + " for a code valid for 10 minutes. Check Spam too. Finish Student Details to create your account.";
    document.getElementById("regOtp").value = "";
    banner.classList.remove("hidden");
    document.getElementById("otpInputWrap").classList.remove("hidden");
    showToast("Verification code sent!", "success");
    document.getElementById("regOtp").focus();
  } catch (err) {
    if (view !== authView) return;
    showToast(err.message, "error");
    countdown(btn, 0, "Send OTP");
  }
}

async function verifyOtp() {
  const email = document.getElementById("regEmail").value.trim();
  const code = document.getElementById("regOtp").value.trim();
  try {
    const res = await apiFetch("/api/auth/verify-otp", {
      method: "POST",
      body: JSON.stringify({ challenge: signupChallenge, code })
    });
    registrationProof = res.proof;
    verifiedRegEmail = res.email;
    document.getElementById("regStep1").classList.add("hidden");
    document.getElementById("registerForm").classList.remove("hidden");
    document.getElementById("regStepInd1").classList.remove("active");
    document.getElementById("regStepInd1").classList.add("done");
    document.getElementById("regStepInd2").classList.add("active");
    document.getElementById("verifiedEmailChip").textContent = `✓ Email verified: ${verifiedRegEmail}`;
    showToast(res.message, "success");
  } catch (err) {
    showToast(err.message, "error");
  }
}

async function completeRegistration(e) {
  e.preventDefault();
  const btn = document.getElementById("btnCompleteRegister");
  btn.disabled = true;
  try {
    const payload = {
      email: verifiedRegEmail,
      proof: registrationProof,
      password: document.getElementById("regPassword").value,
      fullName: document.getElementById("regFullName").value.trim(),
      registrationPending: document.getElementById("regPending").checked,
      rollNo: document.getElementById("regRollNo").value.trim(),
      department: document.getElementById("regDepartment").value.trim(),
      semester: document.getElementById("regSemester").value,
      collegeName: document.getElementById("regCollege").value.trim(),
      phone: document.getElementById("regPhone").value.trim(),
      idCardDataUrl: regIdCardDataUrl
    };
    const res = await apiFetch("/api/auth/register", {
      method: "POST",
      body: JSON.stringify(payload)
    });
    currentUser = res.user;
    closeModal("authModal");
    resetRegisterUi();
    renderAuthState();
    showToast(res.message, "success");
    switchTab("browse");
    await refreshViews();
  } catch (err) {
    showToast(err.message, "error");
  } finally {
    btn.disabled = false;
  }
}

function syncRollField() {
  const pending = document.getElementById("regPending").checked;
  const roll = document.getElementById("regRollNo");
  roll.required = !pending;
  roll.disabled = pending;
  if (pending) roll.value = "";
}

function resetRegisterUi() {
  countdown(document.getElementById("btnSendOtp"), 0, "Send OTP");
  signupChallenge = registrationProof = "";
  verifiedRegEmail = "";
  regIdCardDataUrl = "";
  document.getElementById("registerForm").reset();
  syncRollField();
  document.getElementById("regEmail").value = "";
  document.getElementById("regOtp").value = "";
  document.getElementById("otpBanner").classList.add("hidden");
  document.getElementById("otpInputWrap").classList.add("hidden");
  document.getElementById("regStep1").classList.remove("hidden");
  document.getElementById("registerForm").classList.add("hidden");
  document.getElementById("regStepInd1").className = "step-pill active";
  document.getElementById("regStepInd2").className = "step-pill";
}

async function logout() {
  try { await apiFetch("/api/auth/logout", { method: "POST" }); } catch {}
  clearSession();
  renderAuthState();
  await loadPublicStats();
  showToast("Signed out safely.", "success");
}

function clearSession() {
  directoryControl("reasonDialog").close("cancel");
  reportFilter = "ALL";
  if (currentUser) {
    ++activityRequest;
    document.getElementById("searchInput").value = "";
    for (const id of ["filterCategory","filterLocation","filterStatus"]) document.getElementById(id).value = "ALL";
    ++itemRequest;
    activeDetailItemId = null;
    for (const id of ["inbox","myClaimsList","incomingClaimsList","myItemsList","profileBanner","itemsGrid","pages","detailBody","matchesList"]) {
      document.getElementById(id).replaceChildren();
    }
    document.getElementById("inboxLabel").textContent = "Notifications";
    document.querySelectorAll(".modal:not(.hidden)").forEach(el => closeModal(el.id));
    switchTab("browse");
  }
  currentUser = null;
  clearLegacyToken();
}

function clearLegacyToken() {
  try {
    localStorage.removeItem("campusfind_token");
  } catch (error) {
    console.warn("Could not clear the obsolete browser token; cookie authentication remains active.", error);
  }
}

// ---------- Data Loading ----------
async function loadMeta() {
  meta = await apiFetch("/api/meta");
  populateSelect("filterCategory", meta.categories, true, "All Categories");
  populateSelect("filterLocation", meta.locations, true, "All Locations");
  populateSelect("reportCategory", meta.categories, false);
  populateSelect("reportLocation", meta.locations, false);
}

function populateSelect(id, options, includeAll, allLabel) {
  const select = document.getElementById(id);
  select.innerHTML = includeAll ? `<option value="ALL">${escapeHtml(allLabel)}</option>` : '<option value="">Choose one…</option>';
  options.forEach(opt => {
    const o = document.createElement("option");
    o.value = opt.value;
    o.textContent = opt.label;
    select.appendChild(o);
  });
}

async function loadPublicStats(stats) {
  const status = document.getElementById("publicStatsStatus");
  status.textContent = "Loading campus activity…";
  try {
    const s = await (stats || apiFetch("/api/stats"));
    document.getElementById("landLost").textContent = s.lostOpen;
    document.getElementById("landFound").textContent = s.foundOpen;
    document.getElementById("landReturned").textContent = s.returned;
    document.getElementById("landStudents").textContent = s.verifiedStudents;
    status.textContent = "";
  } catch (error) {
    document.getElementById("landLost").textContent = "--";
    document.getElementById("landFound").textContent = "--";
    document.getElementById("landReturned").textContent = "--";
    document.getElementById("landStudents").textContent = "--";
    status.textContent = "Campus activity is temporarily unavailable.";
    console.error("Public CampusFind statistics could not be loaded.", error);
  }
}

async function refreshDashboard(stats) {
  if (!currentUser) return;
  // Only build the full matches list when the tab is visible.
  const results = await Promise.allSettled([loadStats(stats), loadItems(), loadMatches()]);
  if (results.some(result => result.status === "rejected")) {
    const errors = results
      .filter(result => result.status === "rejected")
      .map(result => result.reason);
    console.error("Some CampusFind dashboard data could not be loaded.", errors);
    showToast("Some dashboard information could not be loaded.", "error");
  }
}

async function loadStats(stats) {
  const status = document.getElementById("dashboardStatsStatus");
  status.textContent = "Loading dashboard statistics…";
  try {
    const s = await (stats || apiFetch("/api/stats"));
    document.getElementById("statLost").textContent = s.lostOpen;
    document.getElementById("statFound").textContent = s.foundOpen;
    document.getElementById("statPending").textContent = s.pendingClaims;
    document.getElementById("statReturned").textContent = s.returned;
    status.textContent = "";
  } catch (error) {
    document.getElementById("statLost").textContent = "--";
    document.getElementById("statFound").textContent = "--";
    document.getElementById("statPending").textContent = "--";
    document.getElementById("statReturned").textContent = "--";
    status.textContent = "Dashboard statistics are temporarily unavailable.";
    throw error;
  }
}

function switchTab(name) {
  if (name === "log" && !currentUser?.canManageUsers) return;
  if (["users","admin"].includes(name) && currentUser?.role !== "ADMIN") return;
  document.querySelectorAll(".tab").forEach(t => {
    const selected = t.dataset.tab === name;
    t.classList.toggle("active", selected);
    t.setAttribute("aria-selected", String(selected));
    t.tabIndex = selected ? 0 : -1;
  });
  document.querySelectorAll(".tab-panel").forEach(p => p.classList.toggle("active", p.id === "tab-" + name));
  if (name === "matches") loadMatches().catch(e => showToast(e.message, "error"));
  if (name === "activity") loadMyActivity().catch(e => showToast(e.message, "error"));
  if (name === "admin") loadAdminClaims();
  if (name === "users") loadDirectory(directoryPage);
  if (name === "log") {
    document.querySelectorAll("#toastContainer .toast-success").forEach(el => el.remove());
    loadActivityLog(1);
  }
}

let reportFilter = "ALL";
let itemRequest = 0;
async function loadItems(page = 1) {
  const request = ++itemRequest;
  const params = new URLSearchParams({
    page: String(page),
    type: reportFilter,
    status: document.getElementById("filterStatus").value,
    category: document.getElementById("filterCategory").value,
    location: document.getElementById("filterLocation").value,
    q: document.getElementById("searchInput").value.trim()
  });

  document.querySelectorAll("[data-kind]").forEach(b =>
    b.setAttribute("aria-pressed", String(b.dataset.kind === reportFilter)));
  const count = ["category","status","location"].filter(key => params.get(key) !== "ALL").length;
  document.getElementById("filterCount").textContent = count ? ` (${count})` : "";
  document.getElementById("btnClearFilters").classList.toggle("hidden",
    !count && reportFilter === "ALL" && !params.get("q"));
  const { items, page: current, totalPages, total } = await apiFetch(`/api/items?${params.toString()}`);
  if (request !== itemRequest || !currentUser) return;
  document.getElementById("resultCount").textContent = `${total} ${total === 1 ? "report" : "reports"}`;
  renderItemGrid("itemsGrid", "emptyItems", items);
  document.getElementById("pages").innerHTML = totalPages > 1 ? `
    <button class="btn btn-ghost" data-action="page" data-page="${current-1}" ${current <= 1 ? "disabled" : ""}>Previous</button>
    <span aria-live="polite">${current} / ${totalPages}</span>
    <button class="btn btn-ghost" data-action="page" data-page="${current+1}" ${current >= totalPages ? "disabled" : ""}>Next</button>` : "";
}

const reportDate = new Intl.DateTimeFormat("en-IN", {day:"numeric", month:"short", year:"numeric"});
function readableDate(value) {
  const date = new Date(value + "T12:00:00");
  return Number.isNaN(date.getTime()) ? escapeHtml(value) : reportDate.format(date);
}

// Drawings are category cues only. Uploaded photos always take priority.
const drawings = {
  wallet: '<rect x="8" y="24" width="94" height="70" rx="10" fill="#683c36"/><path d="M18 37l62-23 9 24" fill="#38817c"/><rect x="8" y="35" width="103" height="68" rx="10" fill="#bc6744"/><rect x="69" y="56" width="46" height="26" rx="8" fill="#824437"/><circle cx="82" cy="69" r="5" fill="#ffd69e"/>',
  laptop: '<rect x="12" y="19" width="96" height="75" rx="7" fill="#203b52"/><rect x="18" y="25" width="84" height="59" rx="3" fill="#8bcfc8"/><path d="M18 80l28-35 19 18 12-13 25 30v4H18" fill="#529ea4"/><circle cx="83" cy="39" r="8" fill="#ffdd9a"/><path d="M1 90h118l-9 10H10z" fill="#71879c"/>',
  bottle: '<rect x="43" y="5" width="34" height="19" rx="5" fill="#284361"/><path d="M47 24h26v9q13 9 13 21v48q0 10-10 10H44q-10 0-10-10V54q0-12 13-21Z" fill="#389db0"/><path d="M34 59h52v30H34z" fill="#e0f7ed"/><path d="M46 51v46" stroke="white" opacity=".5" stroke-width="6"/><path d="M61 64q-14 18 0 18t0-18" fill="#137487"/>',
  earbuds: '<rect x="12" y="41" width="96" height="65" rx="25" fill="#32486a"/><rect x="14" y="38" width="92" height="36" rx="18" fill="#182940"/><path d="M37 38v25m46-25v25" stroke="#fafcff" stroke-width="13"/><g fill="white"><circle cx="42" cy="30" r="16"/><circle cx="78" cy="30" r="16"/></g><path d="M44 28h5m22 0h5" stroke="#354669" stroke-width="7"/><path d="M55 88h10" stroke="#83edd9" stroke-width="4"/>',
  calculator: '<rect x="22" y="6" width="76" height="109" rx="10" fill="#324865"/><rect x="30" y="15" width="60" height="26" rx="4" fill="#c2e6dc"/><path d="M62 33h5m7 0h7" stroke="#496979" stroke-width="4"/>'+Array.from({length:16},(_,i)=>`<rect x="${31+i%4*15}" y="${49+Math.floor(i/4)*15}" width="12" height="11" rx="3" fill="${i%4===3?"#ff9766":"#f4f6fc"}"/>`).join("") ,
  pass: '<rect x="6" y="25" width="108" height="79" rx="10" fill="white"/><path d="M6 45V35q0-10 10-10h88q10 0 10 10v10" fill="#1d857c"/><rect x="53" y="11" width="14" height="25" rx="4" fill="#284059"/><circle cx="33" cy="65" r="11" fill="#f6ae73"/><path d="M16 92q16-30 34 0" fill="#307b9c"/><path d="M60 62h38M60 75h27M60 88h33" stroke="#a1b6c6" stroke-width="5"/>'
};

function itemMedia(item) {
  if (item.imagePath) return `<img src="${escapeAttr(item.imagePath)}" alt="${escapeAttr(item.title)}">`;
  const art = /wallet|purse/i.test(item.title) ? drawings.wallet
    : /laptop|macbook/i.test(item.title) ? drawings.laptop
    : /bottle|flask/i.test(item.title) ? drawings.bottle
    : /earbud|airdope|airpod/i.test(item.title) ? drawings.earbuds
    : /calculator|casio/i.test(item.title) ? drawings.calculator
    : item.category === "ID_CARDS" ? drawings.pass : null;
  return `<div class="drawing" aria-hidden="true">${art
    ? `<svg viewBox="0 0 120 120" stroke-linecap="round">${art}</svg>`
    : CATEGORY_SVGS[item.category] || CATEGORY_SVGS.OTHER}</div>`;
}

function renderItemGrid(gridId, emptyId, items) {
  const grid = document.getElementById(gridId);
  const empty = emptyId ? document.getElementById(emptyId) : null;

  if (!items || items.length === 0) {
    grid.innerHTML = emptyId ? "" : `<p style="color:#64748b;font-size:0.88rem;">No items reported yet.</p>`;
    if (empty) empty.classList.remove("hidden");
    return;
  }

  if (empty) empty.classList.add("hidden");
  grid.innerHTML = items.map(item => {
    const isLost = item.type === "LOST";
    return `
      <article class="item-card" data-id="${escapeAttr(item.id)}">
        <div class="card-media" data-category="${escapeAttr(item.category)}">
          ${itemMedia(item)}
          <div class="badge-row">
            <span class="badge ${isLost ? "badge-lost" : "badge-found"}">${item.type === "LOST" ? "Lost" : "Found"}</span>
          </div>
        </div>
        <div class="card-content">
          <div class="category-line">${escapeHtml(item.categoryLabel)}</div>
          <h3 class="card-title">${escapeHtml(item.title)}</h3>
          <div class="card-place">
            <svg aria-hidden="true" viewBox="0 0 24 24"><path d="M20 10c0 5-8 12-8 12S4 15 4 10a8 8 0 1 1 16 0Z"/><circle cx="12" cy="10" r="3"/></svg>
            ${escapeHtml(item.locationLabel)} · ${readableDate(item.eventDate)}
          </div>
          <p class="card-desc">${escapeHtml(item.description)}</p>
          <div class="card-meta">
            <span class="badge ${statusBadgeClass(item.status)}">${escapeHtml(item.statusLabel)}</span>
            <button class="quiet" aria-label="View details for ${escapeAttr(item.title)}">View details <span aria-hidden="true">→</span></button>
          </div>
        </div>
      </article>
    `;
  }).join("");

  grid.querySelectorAll(".item-card").forEach(card => {
    card.addEventListener("click", () => openDetailModal(card.dataset.id));
  });
}

let matchRequest = 0;
async function loadMatches() {
  const request = ++matchRequest;
  const actor = currentUser;
  const { matches } = await apiFetch("/api/matches");
  if (!actor || actor !== currentUser || request !== matchRequest) return;
  document.getElementById("matchBadge").textContent = matches.length;
  if (!document.querySelector("#tab-matches.active")) return;
  const list = document.getElementById("matchesList");
  const empty = document.getElementById("emptyMatches");

  if (!matches || matches.length === 0) {
    list.innerHTML = "";
    empty.classList.remove("hidden");
    return;
  }

  empty.classList.add("hidden");
  list.innerHTML = matches.map(m => `
    <div class="match-card">
      <div class="match-side">
        <span class="badge badge-lost">LOST · ${escapeHtml(m.lostItemId)}</span>
        <h4>${escapeHtml(m.lostTitle)}</h4>
        <button class="btn btn-ghost btn-sm" data-action="open-item" data-id="${escapeAttr(m.lostItemId)}">View Lost</button>
      </div>
      <div class="match-arrow">↔</div>
      <div class="match-side">
        <span class="badge badge-found">FOUND · ${escapeHtml(m.foundItemId)}</span>
        <h4>${escapeHtml(m.foundTitle)}</h4>
        <button class="btn btn-ghost btn-sm" data-action="open-item" data-id="${escapeAttr(m.foundItemId)}">View &amp; Claim</button>
      </div>
      <div class="match-score-box">
        <div class="match-score">${m.score}% similarity</div>
        <div class="score-bar"><span style="width:${m.score}%"></span></div>
        <div class="match-reasons">${m.reasons.map(r => `<span class="reason-pill">${escapeHtml(r)}</span>`).join("")}</div>
      </div>
    </div>
  `).join("");
}

let activityRequest = 0;
async function loadMyActivity() {
  const request = ++activityRequest;
  const actor = currentUser;
  if (!actor) return;
  loadInbox(actor, request);
  const data = await apiFetch("/api/my/activity");
  if (request !== activityRequest || currentUser !== actor) return;
  Object.assign(currentUser, data.user);
  directoryControl("idAlert").classList.toggle("hidden", currentUser.identityStatus !== "REJECTED");
  const verified = currentUser.role === "ADMIN" || currentUser.identityStatus === "VERIFIED";
  document.getElementById("profileBanner").innerHTML = `
    <div>
      <h2>${escapeHtml(currentUser.fullName)}</h2>
      ${verified ? "" : `<p>${currentUser.identityStatus === "REJECTED"
        ? `<strong>ID needs another photo</strong><br>${escapeHtml(currentUser.identityNote || "Please upload a clearer photo.")}`
        : currentUser.idCardProofPath ? "College ID submitted. Waiting for an admin to review it."
        : "Upload your ID in Profile Settings or ask the Super Admin for an in-person check if it’s unavailable."}</p>
        <p>You can browse and report items. Claims and handovers require approval.</p>`}
      <p class="profile-meta">${escapeHtml(currentUser.rollNo || "Roll pending")} · ${escapeHtml(currentUser.department)} · ${escapeHtml(currentUser.semester)} · ${escapeHtml(currentUser.collegeName)}</p>
    </div>
    <div style="display:flex;align-items:center;gap:10px;flex-wrap:wrap;">
      <span class="verified-badge-light">${escapeHtml(currentUser.identityStatusLabel || "Student")} · ${escapeHtml(currentUser.email)}</span>
      <button class="btn btn-ghost btn-sm" id="btnOpenProfile">${currentUser.identityStatus === "REJECTED" ? "Upload a new ID" : "Profile Settings"}</button>
    </div>
  `;
  const profileButton = document.getElementById("btnOpenProfile");
  if (profileButton) profileButton.addEventListener("click", openProfileModal);

  renderItemGrid("myItemsList", null, data.myItems);
  renderClaimList("incomingClaimsList", data.incomingClaims, verified);
  renderClaimList("myClaimsList", data.myClaims, false, data.myItems.filter(i => i.type === "LOST" && i.status === "OPEN"));
}

let adminRequest = 0;
async function loadAdminClaims() {
  const actor = currentUser;
  const request = ++adminRequest;
  try {
    const [claimsResult, abuseResult] = await Promise.all([
      apiFetch("/api/admin/claims"),
      apiFetch("/api/admin/abuse-reports")
    ]);
    if (actor !== currentUser || request !== adminRequest) return;
    center.claims = claimsResult.claims;
    center.flags = abuseResult.reports;
    renderCenter();
  } catch (error) {
    if (request === adminRequest) showToast(error.message, "error");
  }
}

let directoryRequest = 0, directoryPage = 1, directoryTimer;
const directoryControl = id => document.getElementById(id);

let logRequest = 0, logPage = 1;
const logTime = new Intl.DateTimeFormat("en-IN", {
  dateStyle:"medium", timeStyle:"medium", timeZone:"Asia/Kolkata"
});

function bindActivityLog() {
  directoryControl("logSearch").onsubmit = event => {
    event.preventDefault();
    loadActivityLog(1);
  };
  directoryControl("logReset").onclick = () => {
    directoryControl("logQuery").value = "";
    loadActivityLog(1);
  };
  directoryControl("logPrev").onclick = () => loadActivityLog(logPage - 1);
  directoryControl("logNext").onclick = () => loadActivityLog(logPage + 1);
}

async function loadActivityLog(page) {
  if (!currentUser?.canManageUsers) return;
  const request = ++logRequest;
  const list = directoryControl("logList"), count = directoryControl("logCount");
  const prev = directoryControl("logPrev"), next = directoryControl("logNext");
  prev.disabled = next.disabled = true;
  list.replaceChildren();
  count.textContent = "Loading activity…";
  const params = new URLSearchParams({page, q:directoryControl("logQuery").value.trim()});
  try {
    const data = await apiFetch("/api/admin/activity?" + params);
    if (request !== logRequest || !currentUser?.canManageUsers) return;
    logPage = page;
    prev.disabled = page <= 1;
    next.disabled = !data.hasNext;
    count.textContent = `Page ${page} · ${data.entries.length} shown`;
    if (!data.entries.length) {
      list.textContent = params.get("q") ? "No matching activity. Try another search." :
        "No admin actions yet. New decisions will appear here.";
      return;
    }
    list.innerHTML = data.entries.map(row => `
      <article class="log-entry">
        <div>
          <h3>${escapeHtml(row.action)}</h3>
          <small>${escapeHtml(row.target)}</small>
          <span class="badge ${row.status === "Completed" ? "badge-returned" : row.status === "Failed" ? "badge-lost" : "badge-pending"}">${escapeHtml(row.status)}</span>
        </div>
        <div>
          <strong>${escapeHtml(row.actor)}</strong>
          <small>${escapeHtml(row.role)} · ${escapeHtml(row.actorId)}</small>
          <time datetime="${escapeAttr(row.at)}">${logTime.format(new Date(row.at))} IST</time>
        </div>
        <p><small>Reason</small>${escapeHtml(row.reason)}</p>
      </article>`).join("");
  } catch (error) {
    if (request === logRequest) count.textContent = error.message + " Use Reset to retry.";
  }
}

// Keep internal reasons separate from the feedback sent to students.
function askReason(title, context, forStudent = false, initial = "") {
  const dialog = directoryControl("reasonDialog");
  const input = directoryControl("actionReason");
  directoryControl("reasonTitle").textContent = title;
  directoryControl("reasonContext").textContent = context;
  directoryControl("reasonLabel").textContent = forStudent ? "Reason for the student (required)" : "Reason for the admin log";
  directoryControl("reasonHelp").textContent = forStudent
    ? "The student will see this message. Explain what they should fix. Do not include ID numbers."
    : "Only the Super Admin can read this reason. Leave out passwords, codes and private documents.";
  input.placeholder = forStudent ? "Your name is blurry. Please upload a clear photo of the whole card." : "Briefly explain your decision";
  dialog.querySelector('[value="confirm"]').textContent = forStudent ? "Reject and notify" : "Confirm";
  input.value = initial;
  dialog.returnValue = "";
  input.setCustomValidity("");
  input.oninput = () => input.setCustomValidity(input.value.trim() ? "" : "Enter a reason.");
  return new Promise(resolve => {
    dialog.onclose = () => {
      const reason = dialog.returnValue === "confirm" ? input.value.trim() : "";
      input.value = "";
      resolve(reason);
    };
    dialog.showModal();
  });
}

function bindDirectory() {
  const search = directoryControl("accountSearch");
  const filter = directoryControl("accountFilter");
  search.addEventListener("input", () => {
    clearTimeout(directoryTimer);
    directoryRequest++;
    directoryTimer = setTimeout(() => loadDirectory(1), 250);
  });
  filter.addEventListener("change", () => loadDirectory(1));
  directoryControl("resetUsers").onclick = () => {
    search.value = "";
    filter.value = currentUser?.canManageUsers ? "ALL" : "ID_REVIEW";
    loadDirectory(1);
  };
  directoryControl("usersPrev").onclick = () => loadDirectory(directoryPage - 1);
  directoryControl("usersNext").onclick = () => loadDirectory(directoryPage + 1);
  directoryControl("usersPage").onchange = event => loadDirectory(Number(event.target.value));
  const list = directoryControl("adminStudentsList");
  list.addEventListener("toggle", event => {
    const row = event.target;
    const image = row.querySelector("img[data-card]");
    if (!row.open || !image || image.hasAttribute("src")) return;
    const status = row.querySelector("[role=status]");
    image.onload = () => {
      status.textContent = "If this is the wrong ID or the photo is unclear, explain what the student should change.";
      row.querySelector("[data-verify-id]").disabled = false;
      row.querySelector("[data-reject-id]").disabled = false;
    };
    image.onerror = () => {
      status.textContent = "ID unavailable. Refresh the list before reviewing this student.";
    };
    image.src = image.dataset.card;
  }, true);
  list.addEventListener("click", async event => {
    const reject = event.target.closest("[data-reject-id]");
    if (reject && !reject.disabled) {
      const row = reject.closest("details");
      const reviewedId = row.querySelector("img[data-card]").dataset.card;
      const reason = await askReason("Reject college ID", `What should ${row.querySelector("strong").textContent} correct?`, true);
      if (reason && reject.isConnected) {
        updateAccount(reject, `/api/admin/students/${encodeURIComponent(reject.dataset.rejectId)}/reject`, {reason, reviewedId});
      }
      return;
    }
    const verify = event.target.closest("[data-verify-id]");
    if (verify && !verify.disabled) {
      const row = verify.closest("details");
      const name = row.querySelector("strong").textContent;
      const reviewedId = row.querySelector("img[data-card]").dataset.card;
      const reason = await askReason("Verify student", `Confirm that the uploaded college ID belongs to ${name}. Do not copy the ID number into the log.`);
      if (reason && verify.isConnected) {
        updateAccount(verify, `/api/admin/students/${encodeURIComponent(verify.dataset.verifyId)}/approve`, {reason, reviewedId});
      }
      return;
    }
    const undo = event.target.closest("[data-unverify]");
    if (undo) {
      const row = undo.closest("details");
      const name = row.querySelector("strong").textContent;
      const roll = row.querySelector(".account-roll").textContent;
      const reason = await askReason("Unverify student", `Return ${name} (${roll}, ${undo.dataset.unverify}) to pending review? Their reports will stay visible. Claims and handovers will pause until the Super Admin verifies them again.`);
      if (reason && undo.isConnected) {
        updateAccount(undo, `/api/admin/students/${encodeURIComponent(undo.dataset.unverify)}/unverify`, {reason});
      }
      return;
    }
    if (!currentUser?.canManageUsers) return;
    const button = event.target.closest("[data-access-id]");
    if (!button) return;
    const grant = button.dataset.grant === "true";
    const email = button.closest("details").querySelector(".account-email").textContent;
    const message = grant
      ? "Give " + email + " admin access to claims, proofs and reported posts? This does not verify their student record."
      : "Remove admin access from " + email + "? Their student account will remain.";
    const reason = await askReason(grant ? "Grant admin access" : "Remove admin access", message + " They will be signed out.");
    if (reason) updateAccount(button, "/api/admin/access", {userId:button.dataset.accessId, action:grant ? "grant" : "revoke", reason});
  });
}

async function loadDirectory(page) {
  if (currentUser?.role !== "ADMIN") return;
  const request = ++directoryRequest;
  clearTimeout(directoryTimer);
  const params = new URLSearchParams({page, q:directoryControl("accountSearch").value.trim(),
    filter:directoryControl("accountFilter").value});
  const list = directoryControl("adminStudentsList");
  const count = directoryControl("userCount");
  const pages = directoryControl("usersPage");
  const prev = directoryControl("usersPrev"), next = directoryControl("usersNext");
  prev.disabled = next.disabled = pages.disabled = true;
  count.textContent = "Loading users…";
  list.replaceChildren();
  try {
    const data = await apiFetch("/api/admin/students?" + params);
    if (request !== directoryRequest || currentUser?.role !== "ADMIN") return;
    directoryPage = data.page;
    count.textContent = `${data.total} ${data.total === 1 ? "account" : "accounts"} · Page ${data.page} of ${data.totalPages}`;
    pages.replaceChildren(...Array.from({length:data.totalPages}, (_,i) => new Option(i+1, i+1)));
    pages.value = data.page;
    pages.disabled = data.totalPages === 1;
    prev.disabled = data.page <= 1;
    next.disabled = data.page >= data.totalPages;
    list.innerHTML = data.students.map(accountRow).join("") || "<p>No matching accounts. Try another search or reset the filters.</p>";
  } catch (error) {
    if (request === directoryRequest) count.textContent = error.message + " Use Reset to retry.";
  }
}

function accountRow(s) {
  const admin = s.role === "ADMIN";
  const verified = s.identityStatus === "VERIFIED";
  const manual = !s.idCardProofPath;
  const id = escapeAttr(s.id);
  const undo = !admin && verified
    ? `<button class="btn btn-danger" data-unverify="${id}">Unverify student</button>` : "";
  if (!currentUser.canManageUsers) {
    const card = escapeAttr(s.idCardProofPath || "");
    const review = card && !verified ? `
      <p>${escapeHtml(s.collegeName)} · Check that the name and college match the uploaded ID.</p>
      <a href="${card}" target="_blank" rel="noopener noreferrer">View full college ID ↗</a>
      <img data-card="${card}" alt="Uploaded college ID" style="max-width:100%;max-height:300px;object-fit:contain" />
      <p role="status">Loading ID…</p>
      <div class="claim-actions">
        <button class="btn btn-found" data-verify-id="${id}" disabled>Verify student</button>
        <button class="btn btn-danger" data-reject-id="${id}" disabled>Reject ID</button>
      </div>` : "";
    return `<details class="account-row" name="user-review">
      <summary>
        <span class="account-name"><strong>${escapeHtml(s.fullName)}</strong><small>${escapeHtml(s.department)} · ${id}</small></span>
        <span class="account-roll">${escapeHtml(s.rollNo || "Roll pending")}</span>
        <span class="badge ${verified ? "badge-returned" : "badge-pending"}">${verified ? "Verified" : "Pending"}</span>
      </summary>
      <div class="account-review">${review}${undo}</div>
    </details>`;
  }
  const status = admin ? "Admin" : verified ? "Verified" : s.identityStatus === "REJECTED" ? "Rejected" : "Pending";
  const badge = admin ? "open" : verified ? "returned" : status === "Rejected" ? "rejected" : "pending";
  return `<details class="account-row" name="user-review">
    <summary>
      <span class="account-name"><strong>${escapeHtml(s.fullName)}</strong><span class="account-email">${escapeHtml(s.email)}</span></span>
      <span class="account-roll">${escapeHtml(s.rollNo || "Roll pending")}</span>
      <span class="badge badge-${badge}">${status}</span>
    </summary>
    <div class="account-review">
      <p>${[s.collegeName,s.department,s.semester,s.phone].filter(Boolean).map(escapeHtml).join(" · ")}</p>
      ${s.identityNote ? `<p>${escapeHtml(s.identityNote)}</p>` : ""}
      ${s.idCardProofPath ? `<a href="${escapeAttr(s.idCardProofPath)}" target="_blank" rel="noopener noreferrer">View college ID ↗</a>` : "<p>No college ID uploaded.</p>"}
      ${!admin && !verified ? `
        ${manual ? "<p>For manual approval, confirm the student’s identity in person or with the college. Say how you checked it. The student can see this note.</p>" : ""}
        <label>Review note ${manual ? "(required for approval)" : "(optional)"}
          <input class="input" maxlength="250" id="identity-note-${id}" placeholder="${manual ? "e.g. Confirmed with the department office" : "Feedback for the student"}" />
        </label>
        <div class="claim-actions">
          <button class="btn btn-found" data-action="review-student" data-id="${id}" data-approve="true" data-reviewed-id="${escapeAttr(s.idCardProofPath || "")}" data-manual="${manual}" ${s.emailVerified ? "" : "disabled"}>${manual ? "Approve manually" : "Approve student"}</button>
          ${s.identityStatus === "REJECTED" ? "" : `<button class="btn btn-danger" data-action="review-student" data-id="${id}" data-reviewed-id="${escapeAttr(s.idCardProofPath || "")}" data-approve="false">Reject</button>`}
        </div>` : ""}
      ${undo}
      ${admin || s.emailVerified ? `<div class="role-action"><button class="btn btn-ghost" data-access-id="${id}" data-grant="${!admin}">${admin ? "Remove Admin" : "Make Admin"}</button></div>` : "<p>Email verification required.</p>"}
    </div>
  </details>`;
}

async function updateAccount(button, url, body) {
  const actor = currentUser;
  if (actor?.role !== "ADMIN" || button.disabled) return;
  if (!actor.canManageUsers && !button.matches("[data-unverify], [data-verify-id], [data-reject-id]")) return;
  const actions = button.closest("details").querySelectorAll("button");
  const enabled = [...actions].filter(b => !b.disabled);
  enabled.forEach(b => b.disabled = true);
  try {
    const result = await apiFetch(url, {method:"POST", body:JSON.stringify(body)});
    if (actor !== currentUser) return;
    showToast(result.message, "success");
    await Promise.all([loadDirectory(directoryPage), loadStats()]);
    if (button.hasAttribute("data-unverify")) directoryControl("accountSearch").focus();
  } catch (error) {
    showToast(error.message, "error");
  } finally {
    enabled.forEach(b => b.disabled = false);
  }
}

async function reviewStudentIdentity(button) {
  const id = button.dataset.id;
  const approve = button.dataset.approve === "true";
  const field = directoryControl("identity-note-" + id);
  const note = field.value.trim();
  if (approve && button.dataset.manual === "true" && !note) {
    field.focus();
    showToast("Add how you confirmed this student’s identity.", "error");
    return;
  }
  const email = button.closest("details").querySelector(".account-email").textContent;
  const question = (approve ? "Verify " : "Reject verification for ") + email + "?";
  if (approve && note && !confirm(question)) return;
  const reason = approve ? note || await askReason("Student verification", question)
    : await askReason("Reject college ID", question, true, note);
  if (!reason || !button.isConnected) return;
  updateAccount(button, `/api/admin/students/${encodeURIComponent(id)}/${approve ? "approve" : "reject"}`, {note, reason, reviewedId:button.dataset.reviewedId});
}

const center = {queue:"claims", page:1, claims:[], flags:[]};
const stages = {
  claims: {PENDING:"Needs review", MORE_INFO_REQUESTED:"Waiting for proof", AWAITING_HANDOVER:"Ready for handover", APPROVED:"Returned", REJECTED:"Rejected"},
  flags: {OPEN:"Needs review", REVIEWED:"Reviewed", DISMISSED:"Dismissed", HIDDEN:"Listing hidden", RESTORED:"Listing restored"}
};
const isOpenCase = row => ["PENDING","MORE_INFO_REQUESTED","AWAITING_HANDOVER","OPEN"].includes(row.status);
const rc = id => document.getElementById("rc" + id);

function bindCenter() {
  document.querySelectorAll("[data-queue]").forEach(button => button.onclick = () => {
    center.queue = button.dataset.queue;
    resetCases();
  });
  rc("Scope").onchange = () => { center.page = 1; renderCenter(true); };
  rc("Query").oninput = rc("Status").onchange = () => { center.page = 1; renderCenter(); };
  rc("Reset").onclick = resetCases;
  rc("Refresh").onclick = loadAdminClaims;
  for (const [id,step] of [["Prev",-1],["Next",1]]) rc(id).onclick = () => {
    center.page += step;
    renderCenter();
    rc("Count").focus();
  };
}

function resetCases() {
  center.page = 1;
  rc("Scope").value = "active";
  rc("Query").value = "";
  renderCenter(true);
}

function renderCenter(reset = false) {
  const queue = center.queue, scope = rc("Scope").value;
  const labels = stages[queue], claims = queue === "claims";
  const openCount = list => list.filter(row => !row.demoClaim && isOpenCase(row)).length;
  rc("Claims").textContent = openCount(center.claims) + " active";
  rc("Flags").textContent = openCount(center.flags) + " open";
  document.querySelectorAll("[data-queue]").forEach(b => b.setAttribute("aria-pressed", String(queue === b.dataset.queue)));
  rc("Scope").querySelector('[value="demo"]').disabled = !claims;
  if (reset || !rc("Status").options.length) {
    const options = Object.entries(labels).filter(([status]) => scope === "demo" || isOpenCase({status}) === (scope === "active"));
    rc("Status").replaceChildren(new Option("All statuses",""), ...options.map(([v,k]) => new Option(k,v)));
  }
  const needle = rc("Query").value.trim().toLowerCase();
  const status = rc("Status").value;
  const rows = center[queue].filter(row => {
    if (scope === "demo" ? !row.demoClaim : row.demoClaim || isOpenCase(row) !== (scope === "active")) return false;
    if (status && row.status !== status) return false;
    return !needle || [row.id,row.itemId,row.itemTitle,row.location,row.postedBy,row.claimantName,row.claimantRollNo,
      row.reporterName,row.reason,row.details,row.categoryName].join(" ").toLowerCase().includes(needle);
  });
  const size = 6, pages = Math.max(1,Math.ceil(rows.length / size));
  center.page = Math.max(1,Math.min(center.page,pages));
  rc("Count").textContent = `${rows.length} ${claims ? "ownership claim" : "complaint"}${rows.length === 1 ? "" : "s"}`
    + (pages > 1 ? ` · Page ${center.page} of ${pages}` : "");
  rc("Pages").classList.toggle("hidden", pages === 1);
  rc("Prev").disabled = center.page <= 1;
  rc("Next").disabled = center.page >= pages;
  for (const id of ["adminClaimsList","adminAbuseList"]) directoryControl(id).replaceChildren();
  const list = directoryControl(claims ? "adminClaimsList" : "adminAbuseList");
  list.innerHTML = rows.slice((center.page-1)*size, center.page*size).map(row => caseCard(row, claims)).join("");
  const empty = rc("Empty");
  empty.classList.toggle("hidden", !!rows.length);
  empty.textContent = needle || status ? "No cases match these filters. Clear the search or reset the filters."
    : scope === "demo" ? "No demo claims are available."
    : scope === "closed" ? "No resolved cases yet."
    : claims ? "No active ownership claims. Check Resolved for past decisions or Demo examples for sample claims."
    : "No open complaints. Choose Resolved to review past decisions.";
}

function caseCard(row, claim) {
  const e = escapeHtml, id = escapeAttr(row.id), active = isOpenCase(row);
  const visible = row.itemStatus && !center.flags.some(f => f.itemId === row.itemId && f.status === "HIDDEN");
  const demo = row.demoClaim;
  const title = row.itemTitle || "Unavailable listing";
  const stamp = Date.parse(row.createdAt);
  const poster = row.itemType === "FOUND" ? "Found by" : "Reported lost by";
  const verified = ok => ok ? "Verified student" : "Verification pending";
  const participant = claim
    ? `<div><small>Claimed by</small><strong>${e(row.claimantName)} · ${e(row.claimantRollNo)}</strong><small>${verified(row.claimantVerified)} · ${e(row.claimantDepartment)}</small></div>`
    : `<div><small>Complaint from</small><strong>${e(row.reporterName || "Name unavailable")}</strong><small>${e(row.id)}</small></div>`;
  const view = demo ? "" : visible ? `<button class="quiet" data-action="open-item" data-id="${escapeAttr(row.itemId)}">View listing →</button>`
    : `<small>${row.itemStatus ? "Hidden from students" : "Original listing unavailable"}</small>`;
  let next, actions = "";
  if (claim) {
    const canReview = !row.mine && !demo && visible && active;
    const pending = row.status === "PENDING";
    next = {
      PENDING:"Check the proof. Ask for a detail only the owner would know if you are unsure.",
      MORE_INFO_REQUESTED:"The claimant needs to send more proof in My activity. Their reply will return here for review.",
      AWAITING_HANDOVER:"Meet in person. Confirm the claimant’s six-digit code only at the exchange.",
      APPROVED:"The handover was confirmed. No further action is needed.",
      REJECTED:"This ownership claim was declined."
    }[row.status];
    if (active && !row.participantsVerified) {
      const missing = [!row.claimantVerified && "claimant", !row.posterVerified && "person who posted"].filter(Boolean);
      const hold = missing.length === 2 ? "Both students need verification." : missing.length
        ? "The " + missing[0] + " needs verification." : "Reviewer verification is required.";
      next = hold + " Approval and handover are paused. " + (row.status === "AWAITING_HANDOVER" ? "" : next);
    }
    if (!visible) next = "The original listing is unavailable. This claim is kept for reference.";
    if (row.mine && active) next = "This is your claim. Use My activity to respond. Another reviewer must decide.";
    if (demo) next = "This example shows how a reviewer checks ownership proof. It is excluded from active claims. No action is required.";
    if (canReview && (pending || row.status === "MORE_INFO_REQUESTED")) {
      actions = `<label>Message to claimant<input class="input" data-note maxlength="300" placeholder="Ask for a specific detail or explain your decision"></label>
      <div class="claim-actions">
        ${pending ? `<button class="btn btn-found" data-action="review-claim" data-id="${id}" data-approve="true" ${row.participantsVerified ? "" : "disabled"}>Approve claim</button>` : ""}
        <button class="btn btn-ghost" data-action="request-claim-info" data-id="${id}">${pending ? "Ask for more proof" : "Update request"}</button>
        <button class="btn btn-danger" data-action="review-claim" data-id="${id}" data-approve="false">Reject claim</button>
      </div>`;
    }
    if (canReview && row.participantsVerified && row.status === "AWAITING_HANDOVER")
      actions = `<div class="claim-actions"><input class="input" data-code aria-label="Six-digit handover code" placeholder="6-digit handover code" inputmode="numeric" maxlength="6">
        <button class="btn btn-found" data-action="confirm-handover" data-id="${id}">Confirm handover</button></div>`;
  } else {
    const locked = row.itemStatus === "CLAIM_PENDING" || center.claims.some(c => c.itemId === row.itemId && isOpenCase(c));
    next = {
      OPEN: !visible ? "The post is unavailable. Review the complaint using the information below."
        : locked ? "Resolve the active claim before hiding this listing. You can still review or dismiss the complaint."
        : "Check the listing. Dismiss an unfounded complaint, close after review, or hide a harmful post.",
      REVIEWED:"An admin reviewed this complaint. This status alone does not remove the listing.",
      DISMISSED:"The complaint was dismissed without changing the listing.",
      HIDDEN:"This listing is hidden from browsing and matching. You can restore it after review.",
      RESTORED:"An admin restored this listing after review."
    }[row.status];
    const decide = (status,label,kind) => `<button class="btn btn-${kind}" data-action="resolve-abuse" data-id="${id}" data-status="${status}">${label}</button>`;
    if (active) actions = `<div class="claim-actions">${decide("REVIEWED","Close as reviewed","found")}${decide("DISMISSED","Dismiss complaint","ghost")}${visible && !locked ? decide("HIDDEN","Hide listing","danger") : ""}</div>`;
    if (row.status === "HIDDEN" && row.itemStatus) actions = `<div class="claim-actions">${decide("RESTORED","Restore listing","found")}</div>`;
  }
  return `<article class="claim-box rc-case">
    <header class="rc-head">
      <div class="rc-thumb">${itemMedia({title,category:row.category,imagePath:row.imagePath})}</div>
      <div><small>${demo ? "Demo claim · " : row.demoListing ? "Demo listing · " : ""}${e(row.itemId)} · ${e(row.location || "Location unavailable")}</small>
      <h3>${e(title)}</h3><time>${claim ? "Claimed" : "Reported"} ${Number.isFinite(stamp) ? logTime.format(new Date(stamp))+" IST" : "date unavailable"}</time></div>
      <span class="rc-state ${active ? "" : "done"}">${e(demo ? "Example · " + stages.claims[row.status] : stages[center.queue][row.status] || row.status)}</span>
    </header>
    <div class="rc-grid">${participant}<div><small>${row.itemType ? poster : "Posted by"}</small>
      <strong>${e(row.postedBy || "Name unavailable")}</strong><small>${row.itemStatus ? verified(row.posterVerified) : ""}</small></div></div>
    ${claim ? `<p><strong>Ownership proof</strong><br>${e(row.proofAnswer)}</p>
      ${row.additionalEvidence ? `<p><strong>Additional proof</strong><br>${e(row.additionalEvidence)}</p>` : ""}
      ${row.proofImagePath ? `<img class="claim-proof-img" loading="lazy" src="${escapeAttr(row.proofImagePath)}" alt="Ownership proof">` : ""}
      ${row.reviewerNote ? `<p><strong>Reviewer message</strong><br>${e(row.reviewerNote)}</p>` : ""}
      ${row.claimantEmail || row.claimantPhone ? `<p>Contact · ${e(row.claimantEmail)} ${e(row.claimantPhone)}</p>` : ""}`
    : `<p><strong>Complaint reason</strong><br>${e(row.reason)}${row.details ? "<br>"+e(row.details) : ""}</p>`}
    <div class="rc-main">${row.itemStatus ? `<details><summary>Listing details</summary><p>${e(row.categoryName)} · ${row.itemType === "FOUND" ? "Found" : "Lost"} ${readableDate(row.eventDate)}</p><p>${e(row.description)}</p></details>` : ""}${view}</div>
    <p class="rc-next"><strong>${demo ? "Demo" : active ? "Next step" : "Outcome"}</strong>${e(next)}</p>
    ${actions}
  </article>`;
}

function complaintForm(item) {
  const dialog = directoryControl("flagDialog"), category = directoryControl("flagCategory"), details = directoryControl("flagDetails");
  dialog.querySelector("form").reset();
  directoryControl("flagItem").textContent = item.title + " · " + item.id;
  category.onchange = () => {
    details.required = category.value === "Other";
    directoryControl("flagLabel").textContent = details.required ? "Details (required)" : "Details (optional)";
    details.oninput();
  };
  details.oninput = () => details.setCustomValidity(details.required && !details.value.trim() ? "Explain what is wrong with the listing." : "");
  category.onchange();
  dialog.returnValue = "";
  return new Promise(resolve => {
    dialog.onclose = () => resolve(dialog.returnValue === "send" ? {reason:category.value,details:details.value.trim()} : null);
    dialog.showModal();
  });
}

window.resolveAbuseReport = async function (button) {
  const {id,status} = button.dataset;
  const report = center.flags.find(row => row.id === id);
  if (!report) return;
  const info = {HIDDEN:"Students will no longer see this post. You can restore it from Resolved.",
    RESTORED:"Students will see this post again.",REVIEWED:"Close this complaint without changing the listing.",
    DISMISSED:"Close this complaint as unfounded."};
  const reason = await askReason(button.textContent, report.itemTitle + " · " + report.itemId + ". " + info[status]);
  if (!reason || !button.isConnected) return;
  button.disabled = true;
  try {
    await apiFetch(`/api/admin/abuse-reports/${encodeURIComponent(id)}/status`, {
      method:"POST", body:JSON.stringify({status,reason})
    });
    showToast(stages.flags[status] + " · " + report.itemId, "success");
    await refreshViews();
  } catch (error) {
    button.disabled = false;
    showToast(error.message, "error");
  }
};

function renderClaimList(containerId, claims, canReview, lost = []) {
  const el = document.getElementById(containerId);
  if (!claims || claims.length === 0) {
    el.innerHTML = `<p style="color:#64748b;font-size:0.88rem;">Nothing here yet.</p>`;
    return;
  }
  el.innerHTML = claims.map(c => `
    <div class="claim-box">
      <div class="claim-box-head">
        <div>
          <strong>${escapeHtml(c.itemTitle)}</strong> <small>(${escapeHtml(c.itemId)})</small><br/>
          <span style="font-size:0.82rem;color:#475569;">${escapeHtml(c.claimantName)} (${escapeHtml(c.claimantRollNo)})${c.claimantDepartment ? " · " + escapeHtml(c.claimantDepartment) : ""}</span>
        </div>
        <span class="badge ${c.status === "APPROVED" ? "badge-returned" : c.status === "REJECTED" ? "badge-rejected" : "badge-pending"}">${escapeHtml(c.statusLabel)}</span>
      </div>
      <p style="font-size:0.88rem;"><strong>Proof:</strong> ${escapeHtml(c.proofAnswer)}</p>
      ${claimExtras(c, lost)}
      ${c.proofImagePath ? `<img src="${escapeAttr(c.proofImagePath)}" class="claim-proof-img" style="max-width:min(100%,220px)" alt="Ownership proof" />` : ""}
      ${(c.claimantEmail || c.claimantPhone) ? `<p style="font-size:0.8rem;color:#475569;"><strong>Contact:</strong> ${escapeHtml(c.claimantEmail)} ${escapeHtml(c.claimantPhone)}</p>` : ""}
      ${c.reviewerNote ? `<p style="font-size:0.8rem;color:#475569;"><strong>Note:</strong> ${escapeHtml(c.reviewerNote)}</p>` : ""}
      ${canReview && !c.mine && c.status === "PENDING" ? `
        <div class="claim-actions">
          <input type="text" class="input" style="max-width:220px;" data-note placeholder="Optional review note..." />
          <button class="btn btn-found btn-sm" data-action="review-claim" data-id="${escapeAttr(c.id)}" data-approve="true" ${c.participantsVerified ? "" : "disabled"}>Approve Claim</button>
          <button class="btn btn-ghost btn-sm" data-action="request-claim-info" data-id="${escapeAttr(c.id)}">Request Info</button>
          <button class="btn btn-danger btn-sm" data-action="review-claim" data-id="${escapeAttr(c.id)}" data-approve="false">Reject</button>
        </div>
      ` : ""}
      ${canReview && !c.mine && c.participantsVerified && c.status === "AWAITING_HANDOVER" ? `
        <div class="claim-actions">
          <input type="text" class="input" style="max-width:220px;" data-code maxlength="6" inputmode="numeric" placeholder="6-digit handover code" />
          <button class="btn btn-found btn-sm" data-action="confirm-handover" data-id="${escapeAttr(c.id)}">Confirm Handover</button>
        </div>
      ` : ""}
    </div>
  `).join("");
}

// ---------- Report Modal ----------
function openReportModal(type, existingItem = null) {
  document.getElementById("reportForm").reset();
  document.getElementById("duplicateNotice").classList.add("hidden");
  document.getElementById("reportExtras").open = !!existingItem;
  reportImageDataUrl = "";
  editingItemId = existingItem ? existingItem.id : null;
  document.getElementById("reportImagePreview").classList.add("hidden");
  document.getElementById("reportImagePreview").innerHTML = "";
  document.getElementById("reportType").value = type;
  document.getElementById("reportDate").value = existingItem?.eventDate || new Date().toLocaleDateString("sv-SE");

  const isFound = type === "FOUND";
  document.getElementById("reportDescription").placeholder = isFound
    ? "Blue laptop charger with a black cable. Leave out the answer to your question."
    : "Blue laptop charger with a black cable. Last seen on a study desk.";
  document.getElementById("reportModalTitle").textContent = editingItemId
    ? (isFound ? "Edit Found Item" : "Edit Lost Item")
    : (isFound ? "Report a Found Item" : "Report a Lost Item");
  document.getElementById("reportSubtitle").textContent = isFound
    ? "Keep one detail secret so you can check who owns it. * Required"
    : "Include the colour, brand and where you last saw it. * Required";
  document.getElementById("reportDateLabel").textContent = isFound ? "Date Found *" : "Date Lost *";
  document.getElementById("foundOnlyFields").classList.toggle("hidden", !isFound);
  document.getElementById("lostOnlyFields").classList.toggle("hidden", isFound);
  document.getElementById("reportVerificationQuestion").required = isFound;
  document.getElementById("btnSubmitReport").textContent = editingItemId ? "Save Changes" : "Publish Report";

  if (existingItem) {
    if (existingItem.imagePath) {
      const preview = document.getElementById("reportImagePreview");
      preview.innerHTML = `<img src="${escapeAttr(existingItem.imagePath)}" alt="Current photo">`;
      preview.classList.remove("hidden");
    }
    document.getElementById("reportTitle").value = existingItem.title || "";
    document.getElementById("reportCategory").value = existingItem.category || "OTHER";
    document.getElementById("reportLocation").value = existingItem.location || "OTHER";
    document.getElementById("reportLocationDetail").value = existingItem.locationDetail || "";
    document.getElementById("reportDescription").value = existingItem.description || "";
    document.getElementById("reportVerificationQuestion").value = existingItem.verificationQuestion || "";
    document.getElementById("reportPickupLocation").value = existingItem.pickupLocation || "";
    document.getElementById("reportRewardNote").value = existingItem.rewardNote || "";
  }

  openModal("reportModal");
}

async function submitReport(e) {
  e.preventDefault();
  const btn = document.getElementById("btnSubmitReport");
  if (btn.disabled) return;
  const notice = document.getElementById("duplicateNotice");
  const different = document.getElementById("differentItem");
  const distinctFrom = different.dataset.confirmed;
  notice.classList.add("hidden");
  btn.disabled = true;
  try {
    const payload = {
      distinctFrom: distinctFrom || "",
      type: document.getElementById("reportType").value,
      title: document.getElementById("reportTitle").value.trim(),
      category: document.getElementById("reportCategory").value,
      location: document.getElementById("reportLocation").value,
      locationDetail: document.getElementById("reportLocationDetail").value.trim(),
      eventDate: document.getElementById("reportDate").value,
      description: document.getElementById("reportDescription").value.trim(),
      verificationQuestion: document.getElementById("reportVerificationQuestion").value.trim(),
      pickupLocation: document.getElementById("reportPickupLocation").value.trim(),
      rewardNote: document.getElementById("reportRewardNote").value.trim(),
      imageDataUrl: reportImageDataUrl
    };
    if (editingItemId && currentUser.role === "ADMIN") {
      payload.reason = await askReason("Save report changes", "Explain the change to report " + editingItemId + ".");
      if (!payload.reason) return;
    }
    const url = editingItemId
      ? `/api/items/${encodeURIComponent(editingItemId)}`
      : "/api/items";
    const res = await apiFetch(url, {
      method: editingItemId ? "PUT" : "POST",
      body: JSON.stringify(payload)
    });
    closeModal("reportModal");
    showToast(`${res.message} (${res.item.id})`, "success");
    await refreshViews();
  } catch (err) {
    if (err.duplicateId) {
      const earlier = document.getElementById("openDuplicate");
      document.getElementById("duplicateText").textContent = err.message + " Report " + err.duplicateId;
      earlier.onclick = () => {
        closeModal("reportModal");
        openDetailModal(err.duplicateId);
      };
      different.classList.toggle("hidden", err.exact);
      different.onclick = () => {
        const form = document.getElementById("reportForm");
        different.dataset.confirmed = err.duplicateId;
        try { form.requestSubmit(); }
        finally { delete different.dataset.confirmed; }
      };
      document.getElementById("reportForm").oninput = () => notice.classList.add("hidden");
      notice.classList.remove("hidden");
      earlier.focus();
    } else showToast(err.message, "error");
  } finally {
    btn.disabled = false;
  }
}

// ---------- Item Detail & Proof Claim ----------
window.openDetailModal = async function (itemId) {
  activeDetailItemId = itemId;
  proofImageDataUrl = "";
  try {
    const data = await apiFetch(`/api/items/${encodeURIComponent(itemId)}`);
    if (!currentUser || activeDetailItemId !== itemId) return;
    renderDetailModal(data);
    openModal("detailModal");
  } catch (err) {
    showToast(err.message, "error");
  }
};

function renderDetailModal(data) {
  const { item, authorized, isOwner, claims, matches } = data;
  document.getElementById("detailIdBadge").textContent = `${item.type} · ${item.id}`;
  document.getElementById("detailTitle").textContent = item.title;

  const contactHtml = (item.reporterEmail || item.reporterPhone)
    ? `${escapeHtml(item.reporterEmail)}${item.reporterEmail && item.reporterPhone ? " • " : ""}${escapeHtml(item.reporterPhone)}`
    : `<em>Hidden for privacy until a claim is approved.</em>`;

  const found = item.type === "FOUND";
  const verificationBlock = item.type === "FOUND" && item.verificationQuestion
    ? `<div class="question-callout"><strong>The finder asks</strong><br/>${escapeHtml(item.verificationQuestion)}</div>`
    : "";

  const matchesHtml = matches && matches.length > 0 ? `
    <hr class="divider" />
    <h3 class="sub-heading">Possible Matches</h3>
    <div class="stack-list">
      ${matches.map(m => {
        const otherId = item.type === "LOST" ? m.foundItemId : m.lostItemId;
        const otherTitle = item.type === "LOST" ? m.foundTitle : m.lostTitle;
        return `
          <div class="claim-box">
            <div class="claim-box-head">
              <strong>${escapeHtml(otherTitle)} (${escapeHtml(otherId)})</strong>
              <span class="badge badge-found">${m.score}% similarity</span>
            </div>
            <div class="match-reasons" style="justify-content:flex-start;">${m.reasons.map(r => `<span class="reason-pill">${escapeHtml(r)}</span>`).join("")}</div>
            <div><button class="btn btn-ghost btn-sm" data-action="open-item" data-id="${escapeAttr(otherId)}">Open Match</button></div>
          </div>
        `;
      }).join("")}
    </div>
  ` : "";

  let claimBlock = "";
  if (item.status === "RETURNED") {
    claimBlock = `<div class="verified-chip">✓ This item has been verified and safely returned to its owner.</div>`;
  } else if (!data.canClaim) {
    claimBlock = `<div class="verify-step">An admin needs to verify your student status before you can make or review a claim or hand over an item.
      <button class="btn btn-primary" id="checkIdentity">Check my verification</button></div>`;
  } else if (claims.some(c => c.mine && ["PENDING","MORE_INFO_REQUESTED","AWAITING_HANDOVER"].includes(c.status))) {
    claimBlock = '<p class="verified-chip">Your claim is below. You can also track it in My Activity.</p>';
  } else if (data.awaitingPickup) {
    claimBlock = '<p class="verified-chip">Handover arranged. New claims are paused.</p>';
  } else if (!isOwner) {
    claimBlock = `
      <details class="claim-step">
        <summary>${found ? "This is mine" : "I found this item"} <span aria-hidden="true">＋</span></summary>
        <form id="claimForm" class="claim-box">
          <p>${found ? "Tell the finder how to recognise your item." : "Send the owner a short description of what you found."} Track the reply in My Activity.</p>
          ${verificationBlock}
          <div class="form-group">
            <label for="proofAnswer">${found ? "Your answer or proof of ownership" : "Where did you find it? What does it look like?"} *</label>
            <textarea id="proofAnswer" class="input textarea" rows="3" required
              placeholder="${found ? "For example, my initials are inside the cover." : "I found it near the library. It has a green cover."}"></textarea>
          </div>
          <div class="form-group">
            <label for="proofImage">Supporting photo (optional)</label>
            <input type="file" id="proofImage" class="input" accept="image/jpeg,image/png,image/webp,image/gif" />
          </div>
          <div><button type="submit" class="btn btn-primary" id="btnSubmitClaim">${found ? "Send claim" : "Send details"}</button></div>
        </form>
      </details>
    `;
  }

  const claimsHtml = claims.length > 0 ? claims.map(c => `
    <div class="claim-box">
      <div class="claim-box-head">
        <div><strong>${escapeHtml(c.claimantName)}</strong> (${escapeHtml(c.claimantRollNo)}) · <small>${escapeHtml(c.id)}</small></div>
        <span class="badge ${c.status === "APPROVED" ? "badge-returned" : c.status === "REJECTED" ? "badge-rejected" : "badge-pending"}">${escapeHtml(c.statusLabel)}</span>
      </div>
      <p style="font-size:0.88rem;"><strong>Proof:</strong> ${escapeHtml(c.proofAnswer)}</p>
      ${c.proofImagePath ? `<img src="${escapeAttr(c.proofImagePath)}" class="claim-proof-img" style="max-width:min(100%,220px)" alt="Ownership proof" />` : ""}
      ${(c.claimantEmail || c.claimantPhone) ? `<p style="font-size:0.8rem;color:#475569;"><strong>Contact:</strong> ${escapeHtml(c.claimantEmail)} ${escapeHtml(c.claimantPhone)}</p>` : ""}
      ${c.reviewerNote ? `<p style="font-size:0.8rem;color:#475569;"><strong>Note:</strong> ${escapeHtml(c.reviewerNote)}</p>` : ""}
      ${claimExtras(c, null)}
      ${authorized && !c.mine && c.status === "PENDING" ? `
        <div class="claim-actions">
          <input type="text" class="input" style="max-width:240px;" data-note placeholder="Optional note..." />
          <button class="btn btn-found btn-sm" data-action="review-claim" data-id="${escapeAttr(c.id)}" data-approve="true" ${c.participantsVerified ? "" : "disabled"}>Approve Claim</button>
          <button class="btn btn-ghost btn-sm" data-action="request-claim-info" data-id="${escapeAttr(c.id)}">Request Info</button>
          <button class="btn btn-danger btn-sm" data-action="review-claim" data-id="${escapeAttr(c.id)}" data-approve="false">Reject</button>
        </div>
      ` : ""}
      ${authorized && !c.mine && c.participantsVerified && c.status === "AWAITING_HANDOVER" ? `
        <div class="claim-actions">
          <input type="text" class="input" style="max-width:240px;" data-code maxlength="6" inputmode="numeric" placeholder="6-digit handover code" />
          <button class="btn btn-found btn-sm" data-action="confirm-handover" data-id="${escapeAttr(c.id)}">Confirm Handover</button>
        </div>
      ` : ""}
    </div>
  `).join("") : `<p style="font-size:0.86rem;color:#64748b;">No claims submitted yet.</p>`;

  document.getElementById("detailBody").innerHTML = `
    <div class="detail-grid">
      <div class="detail-img-wrap" data-category="${escapeAttr(item.category)}">${itemMedia(item)}</div>
      <div>
        <div style="display:flex;gap:8px;flex-wrap:wrap;margin-bottom:8px;">
          <span class="badge ${item.type === "LOST" ? "badge-lost" : "badge-found"}">${item.type === "LOST" ? "Lost" : "Found"}</span>
          <span class="badge ${statusBadgeClass(item.status)}">${escapeHtml(item.statusLabel)}</span>
        </div>
        <p style="color:#334155;font-size:0.94rem;">${escapeHtml(item.description)}</p>
        <div class="detail-kv">
          <strong>Category:</strong><span>${escapeHtml(item.categoryLabel)}</span>
          <strong>Location:</strong><span>${escapeHtml(item.locationLabel)}${item.locationDetail ? " — " + escapeHtml(item.locationDetail) : ""}</span>
          <strong>${escapeHtml(item.dateLabel)}:</strong><span>${readableDate(item.eventDate)}</span>
          ${item.pickupLocation ? `<strong>Kept at:</strong><span>${escapeHtml(item.pickupLocation)}</span>` : ""}
          ${item.rewardNote ? `<strong>Note/Reward:</strong><span>${escapeHtml(item.rewardNote)}</span>` : ""}
          <strong>Posted by:</strong><span>${escapeHtml(item.reporterName)} (${escapeHtml(item.reporterRollNo)})${item.reporterDepartment ? " · " + escapeHtml(item.reporterDepartment) : ""}</span>
          <strong>Contact:</strong><span>${contactHtml}</span>
        </div>
        ${claimBlock}
      </div>
    </div>
    ${claims.length || isOwner ? `<h3 class="sub-heading">Claims (${claims.length})</h3>
      <div class="stack-list">${claimsHtml}</div>` : ""}
    ${matchesHtml}
    <div class="detail-actions">
      ${authorized ? `${item.status !== "RETURNED" ? '<button class="btn btn-ghost btn-sm" id="btnEditItem">Edit post</button>' : ""}
        <button class="btn btn-danger btn-sm" id="btnDeleteItem">Delete post</button>`
        : '<button class="quiet" id="btnReportAbuse">Report a problem with this post</button>'}
    </div>
  `;

  document.getElementById("checkIdentity")?.addEventListener("click", () => {
    closeModal("detailModal");
    switchTab("activity");
    document.getElementById("profileBanner").scrollIntoView();
  });

  const proofInput = document.getElementById("proofImage");
  if (proofInput) {
    proofInput.addEventListener("change", async (e) => {
      const f = e.target.files[0];
      if (!f) { proofImageDataUrl = ""; return; }
      try { proofImageDataUrl = await readFileAsDataUrl(f); }
      catch (err) { showToast(err.message, "error"); e.target.value = ""; }
    });
  }

  const claimForm = document.getElementById("claimForm");
  if (claimForm) {
    claimForm.addEventListener("submit", async (e) => {
      e.preventDefault();
      const btn = document.getElementById("btnSubmitClaim");
      btn.disabled = true;
      try {
        const res = await apiFetch(`/api/items/${encodeURIComponent(item.id)}/claims`, {
          method: "POST",
          body: JSON.stringify({
            proofAnswer: document.getElementById("proofAnswer").value.trim(),
            proofImageDataUrl
          })
        });
        showToast(res.message, "success");
        await refreshViews();
      } catch (err) {
        showToast(err.message, "error");
      } finally {
        btn.disabled = false;
      }
    });
  }

  const delBtn = document.getElementById("btnDeleteItem");
  if (delBtn) {
    delBtn.addEventListener("click", async () => {
      const admin = currentUser.role === "ADMIN";
      const reason = admin ? await askReason("Delete report", "Permanently delete " + item.title + "?") : "";
      if (admin ? !reason : !confirm("Delete this post permanently?")) return;
      try {
        await apiFetch(`/api/items/${encodeURIComponent(item.id)}`, { method: "DELETE", body:JSON.stringify({reason}) });
        closeModal("detailModal");
        showToast("Post deleted.", "success");
        await refreshViews();
      } catch (err) {
        showToast(err.message, "error");
      }
    });
  }
  const editBtn = document.getElementById("btnEditItem");
  if (editBtn) {
    editBtn.addEventListener("click", () => {
      closeModal("detailModal");
      openReportModal(item.type, item);
    });
  }
  const abuseBtn = document.getElementById("btnReportAbuse");
  if (abuseBtn) {
    abuseBtn.addEventListener("click", async () => {
      const complaint = await complaintForm(item);
      if (!complaint || !abuseBtn.isConnected) return;
      abuseBtn.disabled = true;
      try {
        await apiFetch(`/api/items/${encodeURIComponent(item.id)}/report-abuse`, {
          method: "POST",
          body: JSON.stringify(complaint)
        });
        abuseBtn.textContent = "Complaint sent to admins";
        showToast("Complaint sent to admins.", "success");
      } catch (err) {
        abuseBtn.disabled = false;
        showToast(err.message, "error");
      }
    });
  }
}

window.reviewClaim = async function (claimId, approve, box) {
  const noteEl = box.querySelector("[data-note]");
  const note = noteEl ? noteEl.value.trim() : "";
  try {
    const action = approve ? "approve" : "reject";
    const reason = currentUser.role === "ADMIN" && !note
      ? await askReason(approve ? "Approve claim" : "Reject claim", "Explain your decision for " + claimId + ".")
      : note;
    if (currentUser.role === "ADMIN" && !reason) return;
    const res = await apiFetch(`/api/claims/${encodeURIComponent(claimId)}/${action}`, {
      method: "POST",
      body: JSON.stringify({ note, reason })
    });
    showToast(res.message, "success");
    await refreshViews();
  } catch (err) {
    showToast(err.message, "error");
  }
};

window.requestClaimInfo = async function (claimId, box) {
  const noteEl = box.querySelector("[data-note]");
  const note = noteEl?.value.trim() || "Please provide additional ownership details.";
  if (currentUser.role === "ADMIN" && !noteEl?.value.trim()) {
    noteEl?.focus();
    return showToast("Tell the claimant what additional information you need.", "error");
  }
  try {
    await apiFetch(`/api/claims/${encodeURIComponent(claimId)}/request-info`, {
      method: "POST",
      body: JSON.stringify({ note })
    });
    showToast("Additional evidence requested.", "success");
    await refreshViews();
  } catch (err) {
    showToast(err.message, "error");
  }
};

window.confirmHandover = async function (claimId, box) {
  const codeEl = box.querySelector("[data-code]");
  const code = codeEl ? codeEl.value.trim() : "";
  if (!/^\d{6}$/.test(code)) {
    showToast("Enter the 6-digit handover code.", "error");
    return;
  }
  try {
    const res = await apiFetch(`/api/claims/${encodeURIComponent(claimId)}/confirm-handover`, {
      method: "POST",
      body: JSON.stringify({ code })
    });
    showToast(res.message, "success");
    await refreshViews();
  } catch (err) {
    showToast(err.message, "error");
  }
};

function openProfileModal() {
  document.getElementById("pendingRoll").classList.toggle("hidden", !!currentUser.rollNo);
  document.getElementById("profileRoll").value = "";
  document.getElementById("profilePhone").value = currentUser.phone || "";
  document.getElementById("profileDepartment").value = currentUser.department || "";
  document.getElementById("profileSemester").value = currentUser.semester || "";
  document.getElementById("profileIdCard").value = "";
  profileIdCardDataUrl = "";
  openModal("profileModal");
  if (currentUser.identityStatus === "REJECTED") document.getElementById("profileIdCard").focus();
}

async function saveProfile(e) {
  e.preventDefault();
  const button = document.getElementById("btnSaveProfile");
  button.disabled = true;
  try {
    const res = await apiFetch("/api/profile", {
      method: "PUT",
      body: JSON.stringify({
        rollNo: document.getElementById("profileRoll").value.trim(),
        phone: document.getElementById("profilePhone").value.trim(),
        department: document.getElementById("profileDepartment").value.trim(),
        semester: document.getElementById("profileSemester").value.trim(),
        idCardDataUrl: profileIdCardDataUrl
      })
    });
    currentUser = res.user;
    closeModal("profileModal");
    renderAuthState();
    showToast(res.message, "success");
    await loadMyActivity();
  } catch (err) {
    showToast(err.message, "error");
  } finally {
    button.disabled = false;
  }
}

// ---------- Helpers ----------
function readFileAsDataUrl(file) {
  return new Promise((resolve, reject) => {
    if (file.size > 5 * 1024 * 1024) {
      reject(new Error("Image must be 5 MB or smaller."));
      return;
    }
    const reader = new FileReader();
    reader.onload = () => resolve(reader.result);
    reader.onerror = () => reject(new Error("Failed to read image file."));
    reader.readAsDataURL(file);
  });
}

function statusBadgeClass(status) {
  if (status === "RETURNED") return "badge-returned";
  if (status === "CLAIM_PENDING") return "badge-pending";
  return "badge-open";
}

let previousFocus;
function openModal(id) {
  const modal = document.getElementById(id);
  if (modal.classList.contains("hidden")) previousFocus = document.activeElement;
  modal.classList.remove("hidden");
  document.body.style.overflow = "hidden";
  modal.querySelector(".modal-dialog").scrollTop = 0;
  modal.querySelector(".modal-close").focus({preventScroll:true});
}
function closeModal(id) {
  const modal = document.getElementById(id);
  if (modal.classList.contains("hidden")) return;
  modal.classList.add("hidden");
  document.body.style.overflow = "";
  previousFocus?.focus({preventScroll:true});
}

document.addEventListener("keydown", event => {
  if (directoryControl("reasonDialog").open || directoryControl("flagDialog").open) return;
  const modal = document.querySelector(".modal:not(.hidden)");
  if (!modal) return;
  if (event.key === "Escape") closeModal(modal.id);
  if (event.key !== "Tab") return;
  const controls = [...modal.querySelectorAll("button,input,textarea,select,summary,a[href]")]
    .filter(el => !el.disabled && el.getClientRects().length);
  const first = controls[0], last = controls.at(-1);
  if (document.activeElement === (event.shiftKey ? first : last)) {
    event.preventDefault();
    (event.shiftKey ? last : first).focus();
  }
});

function showToast(message, type = "info") {
  const container = document.getElementById("toastContainer");
  const el = document.createElement("div");
  el.className = `toast ${type === "success" ? "toast-success" : type === "error" ? "toast-error" : ""}`;
  el.textContent = message;
  container.appendChild(el);
  setTimeout(() => el.remove(), 4200);
}

function escapeHtml(value) {
  return String(value ?? "")
    .replaceAll("&", "&amp;")
    .replaceAll("<", "&lt;")
    .replaceAll(">", "&gt;")
    .replaceAll('"', "&quot;")
    .replaceAll("'", "&#39;");
}

function escapeAttr(value) { return escapeHtml(value); }

async function refreshViews() {
  if (!currentUser) return;
  const jobs = [refreshDashboard()];
  if (document.querySelector("#tab-activity.active")) jobs.push(loadMyActivity());
  if (document.querySelector("#tab-admin.active")) jobs.push(loadAdminClaims());
  if (activeDetailItemId && document.querySelector("#detailModal:not(.hidden)")) {
    jobs.push(openDetailModal(activeDetailItemId));
  }
  await Promise.all(jobs);
}

async function loadInbox(actor, request) {
  const inbox = document.getElementById("inbox");
  const label = document.getElementById("inboxLabel");
  try {
    const { notifications, unreadCount } = await apiFetch("/api/notifications");
    if (request !== activityRequest || currentUser !== actor) return;
    label.textContent = `Notifications · ${unreadCount} unread`;
    inbox.innerHTML = unreadCount ? '<button class="btn btn-ghost btn-sm" data-action="read">Mark all as read</button>' : "";
    if (!notifications.length) inbox.textContent = "No notifications yet.";
    for (const n of notifications.sort((a,b) => String(b.createdAt).localeCompare(String(a.createdAt)))) {
      const legacy = n.type === "HANDOVER" && /handover code:/i.test(n.title);
      const row = document.createElement("div");
      row.className = "claim-box";
      const title = legacy ? "Claim approved" : n.title;
      const message = legacy ? "See your claim below for the current handover status." : n.message;
      row.innerHTML = `<strong>${n.read ? "" : "New · "}${escapeHtml(title)}</strong>
        <p>${escapeHtml(message)}</p>
        ${n.linkItemId ? `<button class="btn btn-sm btn-ghost" data-action="open-item" data-id="${escapeAttr(n.linkItemId)}">View report</button>` : ""}`;
      inbox.append(row);
    }
  } catch (err) {
    if (request === activityRequest) label.textContent = "Notifications unavailable · reopen My Activity to retry";
  }
}

async function markNotificationsRead() {
  try {
    await apiFetch("/api/notifications/read-all", {method:"POST", body:"{}"});
    await loadInbox(currentUser, activityRequest);
  } catch (err) { showToast(err.message, "error"); }
}

function claimExtras(c, lost) {
  const id = escapeAttr(c.id);
  let html = c.additionalEvidence ? `<p><strong>Additional evidence</strong> · ${escapeHtml(c.additionalEvidence)}</p>` : "";
  if (!c.participantsVerified && ["PENDING","AWAITING_HANDOVER","MORE_INFO_REQUESTED"].includes(c.status)) {
    html += '<p class="highlight-box">Approval and handover are paused until both students are verified.</p>';
  }
  if (!c.mine || (currentUser.role !== "ADMIN" && currentUser.identityStatus !== "VERIFIED")) return html;
  if (lost) html += `<button class="btn btn-sm btn-ghost" data-action="open-item" data-id="${escapeAttr(c.itemId)}">View report and contact status</button>`;
  if (c.status === "MORE_INFO_REQUESTED") {
    html += `<label>Additional evidence<textarea class="input" rows="3" maxlength="1000" placeholder="Answer the reviewer's question"></textarea></label>
      <label style="min-width:0">Optional replacement proof photo<input class="input" style="max-width:100%" type="file" accept="image/jpeg,image/png,image/webp,image/gif"></label>
      <button class="btn btn-primary" data-action="reply" data-id="${id}">Send evidence</button>`;
  } else if (c.status === "AWAITING_HANDOVER" && c.handoverCode) {
    html += `<div class="highlight-box">Handover code <strong>${escapeHtml(c.handoverCode)}</strong>
      Share this code only at the in-person exchange once you have checked the item.</div>`;
  } else if (!c.linked && c.status === "APPROVED" && c.itemId.startsWith("FND") && lost?.length) {
    html += `<label>Recovered this item? Choose your related lost report.
      <select class="input"><option value="">Select a report</option>
        ${lost.map(i => `<option value="${escapeAttr(i.id)}">${escapeHtml(i.title)} · ${escapeHtml(i.id)}</option>`).join("")}
      </select></label>
      <button class="btn btn-found" data-action="close-lost" data-id="${id}">Close related lost report</button>`;
  }
  return html;
}

async function submitEvidence(button, box, id) {
  const evidence = box.querySelector("textarea").value.trim();
  if (!evidence) return showToast("Please describe your evidence.", "error");
  button.disabled = true;
  try {
    const photo = box.querySelector('input[type="file"]').files[0];
    const proofImageDataUrl = photo ? await readFileAsDataUrl(photo) : "";
    await apiFetch(`/api/claims/${encodeURIComponent(id)}/add-evidence`, {
      method:"POST", body:JSON.stringify({ evidence, proofImageDataUrl })
    });
    showToast("Evidence sent for review.", "success");
    await refreshViews();
  } catch (err) { showToast(err.message, "error"); }
  finally { button.disabled = false; }
}

async function closeRecovered(button, box, id) {
  const select = box.querySelector("select");
  const lostId = select.value;
  if (!lostId) return showToast("Select your lost report first.", "error");
  if (!confirm("Mark " + select.selectedOptions[0].text + " as returned? Only close the matching report.")) return;
  button.disabled = true;
  try {
    await apiFetch(`/api/claims/${encodeURIComponent(id)}/close-lost`, {
      method:"POST", body:JSON.stringify({lostId})
    });
    showToast("Lost report closed.", "success");
    await refreshViews();
  } catch (err) { showToast(err.message, "error"); }
  finally { button.disabled = false; }
}
