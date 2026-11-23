const { useState, useEffect, useMemo } = React;

const API_BASE = '/api/v1';

// Natural Tones Status Badges
function StatusBadge({ status }) {
  const styles = {
    ACTIVE: 'bg-emerald-100 text-emerald-800 border-emerald-300',
    AUTHORIZED: 'bg-emerald-100 text-emerald-800 border-emerald-300',
    SUCCESS: 'bg-emerald-100 text-emerald-800 border-emerald-300',
    PENDING: 'bg-amber-100 text-amber-800 border-amber-300',
    PENDING_PAYMENT: 'bg-amber-100 text-amber-800 border-amber-300',
    PAYMENT_PENDING: 'bg-amber-100 text-amber-800 border-amber-300',
    EXPIRED: 'bg-stone-100 text-stone-700 border-stone-300',
    LOCKED: 'bg-rose-100 text-rose-800 border-rose-300',
    DISABLED: 'bg-red-100 text-red-800 border-red-300',
    REVOKED: 'bg-red-100 text-red-800 border-red-300',
    FAILED: 'bg-red-100 text-red-800 border-red-300',
    RESET: 'bg-blue-100 text-blue-800 border-blue-300',
    CANCELLED: 'bg-gray-100 text-gray-700 border-gray-300',
    COMPLIMENTARY: 'bg-purple-100 text-purple-800 border-purple-300',
    LIFETIME_FREE: 'bg-amber-100 text-amber-900 border-amber-400 font-bold',
    ADMIN_LIFETIME_FREE: 'bg-amber-100 text-amber-900 border-amber-400 font-bold',
    ADMIN_REVOKE: 'bg-rose-100 text-rose-800 border-rose-300',
    ADMIN: 'bg-blue-100 text-blue-800 border-blue-300',
    PAYMENT: 'bg-emerald-100 text-emerald-800 border-emerald-300',
  };

  const displayLabel = status === 'LIFETIME_FREE' || status === 'ADMIN_LIFETIME_FREE' ? '⭐ Free User' : status;

  return (
    <span className={`inline-flex items-center whitespace-nowrap px-2.5 py-0.5 rounded-full text-xs font-semibold border ${styles[status] || 'bg-gray-100 text-gray-700 border-gray-200'}`}>
      {displayLabel}
    </span>
  );
}

function decodeAdminSession(token) {
  if (!token) return null;

  try {
    const parts = token.split('.');
    if (parts.length !== 3) return null;

    // JWT uses base64url. Decode only for restoring non-sensitive UI identity
    // after refresh; all authorization continues to be enforced server-side.
    const normalized = parts[1].replace(/-/g, '+').replace(/_/g, '/');
    const padded = normalized.padEnd(Math.ceil(normalized.length / 4) * 4, '=');
    const payload = JSON.parse(atob(padded));

    if (payload.type !== 'admin_session' || !payload.email) return null;

    return {
      id: payload.sub || null,
      email: payload.email,
      role: payload.role || null,
      mustChangePassword: !!payload.mustChangePassword,
    };
  } catch {
    return null;
  }
}

const ADMIN_TAB_IDS = new Set([
  'dashboard',
  'users',
  'plans',
  'payments',
  'config',
  'flags',
  'announcements',
  'audit',
]);

function getAdminTabFromLocation() {
  const hashTab = (window.location.hash || '').replace(/^#/, '').trim();
  return ADMIN_TAB_IDS.has(hashTab) ? hashTab : 'dashboard';
}

const ADMIN_THEME_STORAGE_KEY = 'rb_admin_theme';

function getStoredAdminThemePreference() {
  try {
    const stored = localStorage.getItem(ADMIN_THEME_STORAGE_KEY);
    return ['light', 'dark', 'system'].includes(stored) ? stored : 'system';
  } catch {
    return 'system';
  }
}

function resolveAdminTheme(preference) {
  if (preference === 'light' || preference === 'dark') return preference;
  return window.matchMedia && window.matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light';
}

function applyAdminTheme(preference) {
  const resolved = resolveAdminTheme(preference);
  document.documentElement.dataset.theme = resolved;
  document.documentElement.dataset.themePreference = preference;
  document.documentElement.style.colorScheme = resolved;

  const themeColor = document.querySelector('meta[name="theme-color"]');
  if (themeColor) {
    themeColor.setAttribute('content', resolved === 'dark' ? '#0D130F' : '#1E3A24');
  }
}

const {
  formatAdminDate,
  formatAdminDateTime,
  formatRemainingMembership,
} = window.RideBossAdminTime;

function formatDisplayOrderId(orderId) {
  const raw = String(orderId || '').trim();
  if (!raw) return '—';
  const match = raw.match(/([A-Za-z0-9]{8})$/);
  return match ? `RB-${match[1].toUpperCase()}` : raw;
}

function App() {
  const storedAdminToken = localStorage.getItem('rb_admin_token') || '';
  const [admin, setAdmin] = useState(() => decodeAdminSession(storedAdminToken));
  const [token, setToken] = useState(storedAdminToken);
  const [activeTab, setActiveTab] = useState(() => getAdminTabFromLocation());
  const [loading, setLoading] = useState(false);
  const [errorMsg, setErrorMsg] = useState('');
  const [warningMsg, setWarningMsg] = useState('');
  const [successMsg, setSuccessMsg] = useState('');
  const [themePreference, setThemePreference] = useState(() => getStoredAdminThemePreference());

  // PWA & Mobile states
  const [deferredInstallPrompt, setDeferredInstallPrompt] = useState(null);
  const [isStandalone, setIsStandalone] = useState(false);
  const [isMobileMenuOpen, setIsMobileMenuOpen] = useState(false);
  const [showIosGuide, setShowIosGuide] = useState(false);

  // Login form state
  const [loginEmail, setLoginEmail] = useState('');
  const [loginPassword, setLoginPassword] = useState('');
  const [showPasswordChangeModal, setShowPasswordChangeModal] = useState(false);
  const [currPassword, setCurrPassword] = useState('');
  const [newPassword, setNewPassword] = useState('');

  // Data states
  const [metrics, setMetrics] = useState(null);
  const [dashboardRefreshState, setDashboardRefreshState] = useState('idle');
  const [usersData, setUsersData] = useState({ users: [], total: 0, page: 1, totalPages: 1, limit: 25 });
  const [userSearch, setUserSearch] = useState('');
  const [userSearchInput, setUserSearchInput] = useState('');
  const [userStatusFilter, setUserStatusFilter] = useState('');
  const [userPage, setUserPage] = useState(1);
  const [selectedUser, setSelectedUser] = useState(null);

  // Present one official Admin identity everywhere in the Admin UI.
  const OFFICIAL_ADMIN_NAME = 'Ride Boss Admin';
  const OFFICIAL_ADMIN_EMAIL = 'ridebossofficial@gmail.com';

  const isAdminDriver = (user) => {
    const email = user?.email?.trim().toLowerCase();
    return !!user?.adminRole ||
      (!!email && email === OFFICIAL_ADMIN_EMAIL) ||
      (!!email && !!admin?.email && email === admin.email.trim().toLowerCase());
  };

  const displayDriverName = (user) =>
    isAdminDriver(user) ? OFFICIAL_ADMIN_NAME : (user?.name || '—');

  const displayDriverEmail = (user) =>
    isAdminDriver(user) ? OFFICIAL_ADMIN_EMAIL : (user?.email || '—');

  const membershipDisplayStatus = (user) => {
    if (isAdminDriver(user)) return 'ADMIN';
    if (user?.isLifetimeFree || user?.membership?.isLifetime || user?.membership?.status === 'LIFETIME_FREE') {
      return 'LIFETIME_FREE';
    }
    if (user?.accountStatus === 'PENDING_PAYMENT' || user?.accountStatus === 'PAYMENT_PENDING') {
      return 'PENDING_PAYMENT';
    }
    return user?.membership?.isActive ? 'ACTIVE' : 'EXPIRED';
  };

  const [plans, setPlans] = useState([]);
  const [paymentsData, setPaymentsData] = useState({ payments: [], total: 0, page: 1, totalPages: 1, limit: 25 });
  const [paymentStatusFilter, setPaymentStatusFilter] = useState('');
  const [paymentSearch, setPaymentSearch] = useState('');
  const [paymentSearchInput, setPaymentSearchInput] = useState('');
  const [showArchivedPayments, setShowArchivedPayments] = useState(false);
  const [paymentPage, setPaymentPage] = useState(1);
  const [appConfig, setAppConfig] = useState(null);
  const [appVersions, setAppVersions] = useState([]);
  const [releaseForm, setReleaseForm] = useState({ versionCode: '', versionName: '', releaseNotes: '' });
  const [releasePublishing, setReleasePublishing] = useState(false);
  const [featureFlags, setFeatureFlags] = useState([]);
  const [announcements, setAnnouncements] = useState([]);
  const [auditLogs, setAuditLogs] = useState({ logs: [], total: 0, page: 1, totalPages: 1, limit: 25 });
  const [auditPage, setAuditPage] = useState(1);

  // Action Modals State
  const [actionModal, setActionModal] = useState(null); // { type: 'lock'|'grant'|'reset_device'|'edit_plan'|'create_announcement'|'activate_paid_plan', data: {} }
  const [actionReason, setActionReason] = useState('');
  const [actionDays, setActionDays] = useState(15);
  const [actionPlanForm, setActionPlanForm] = useState({ name: '', priceRupees: 79, durationDays: 3, displayOrder: 1, isEnabled: true });
  const [actionAnnouncementForm, setActionAnnouncementForm] = useState({ title: '', message: '', startDate: '', endDate: '', isEnabled: true, actionText: '', actionUrl: '' });
  const [recoveryPlans, setRecoveryPlans] = useState([]);
  const [recoveryPlanId, setRecoveryPlanId] = useState('');
  const [recoveryPlansLoading, setRecoveryPlansLoading] = useState(false);
  const [recoveryPlansError, setRecoveryPlansError] = useState('');
  const [recoveryUtr, setRecoveryUtr] = useState('');
  const [recoveryNote, setRecoveryNote] = useState('');
  const currentAppRelease = appVersions.find((release) => release.isCurrent) || null;

  // Keep Admin section navigation in browser history so Back/Forward moves
  // between Dashboard, Payment Ledger, Users, etc. instead of leaving the site.
  const navigateAdminTab = (tab, options = {}) => {
    if (!ADMIN_TAB_IDS.has(tab)) return;

    setActiveTab(tab);

    const nextUrl = `${window.location.pathname}${window.location.search}#${tab}`;
    const currentTab = getAdminTabFromLocation();
    const state = { ...(window.history.state || {}), rbAdminTab: tab };

    if (options.replace) {
      window.history.replaceState(state, '', nextUrl);
    } else if (currentTab !== tab) {
      window.history.pushState(state, '', nextUrl);
    }
  };

  useEffect(() => {
    const initialTab = getAdminTabFromLocation();
    const currentState = window.history.state || {};
    const initialUrl = `${window.location.pathname}${window.location.search}#${initialTab}`;

    // Normalize the first Admin entry without adding an extra browser-history step.
    if (window.location.hash !== `#${initialTab}` || currentState.rbAdminTab !== initialTab) {
      window.history.replaceState({ ...currentState, rbAdminTab: initialTab }, '', initialUrl);
    }

    const handlePopState = () => {
      setActiveTab(getAdminTabFromLocation());
      setIsMobileMenuOpen(false);
    };

    window.addEventListener('popstate', handlePopState);
    return () => window.removeEventListener('popstate', handlePopState);
  }, []);

  // Keep Light / Dark / System theme synchronized across browser and installed PWA.
  useEffect(() => {
    try {
      localStorage.setItem(ADMIN_THEME_STORAGE_KEY, themePreference);
    } catch {}

    applyAdminTheme(themePreference);

    const media = window.matchMedia ? window.matchMedia('(prefers-color-scheme: dark)') : null;
    if (!media || themePreference !== 'system') return undefined;

    const handleSystemThemeChange = () => applyAdminTheme('system');
    if (media.addEventListener) {
      media.addEventListener('change', handleSystemThemeChange);
      return () => media.removeEventListener('change', handleSystemThemeChange);
    }

    media.addListener(handleSystemThemeChange);
    return () => media.removeListener(handleSystemThemeChange);
  }, [themePreference]);

  // PWA install listener
  useEffect(() => {
    const handleBeforeInstall = (e) => {
      e.preventDefault();
      setDeferredInstallPrompt(e);
    };

    const handleAppInstalled = () => {
      setIsStandalone(true);
      setDeferredInstallPrompt(null);
      setSuccessMsg('Ride Boss Admin installed to Home Screen!');
    };

    window.addEventListener('beforeinstallprompt', handleBeforeInstall);
    window.addEventListener('appinstalled', handleAppInstalled);

    if (window.matchMedia('(display-mode: standalone)').matches || window.navigator.standalone === true) {
      setIsStandalone(true);
    }

    return () => {
      window.removeEventListener('beforeinstallprompt', handleBeforeInstall);
      window.removeEventListener('appinstalled', handleAppInstalled);
    };
  }, []);

  const handleInstallPwa = async () => {
    if (deferredInstallPrompt) {
      deferredInstallPrompt.prompt();
      const { outcome } = await deferredInstallPrompt.userChoice;
      if (outcome === 'accepted') {
        setSuccessMsg('Installing Ride Boss Admin PWA...');
      }
      setDeferredInstallPrompt(null);
    } else {
      // If on iOS or browsers without direct prompt
      const isIos = /iPad|iPhone|iPod/.test(navigator.userAgent) && !window.MSStream;
      if (isIos) {
        setShowIosGuide(true);
      } else {
        alert('To add to Home Screen: Tap your browser menu (⋮ or Share) and select "Add to Home screen" or "Install App".');
      }
    }
  };

  // Helper for authenticated API calls
  const apiCall = async (endpoint, options = {}) => {
    setLoading(true);
    setErrorMsg('');
    try {
      const headers = {
        ...(options.body !== undefined && options.body !== null ? { 'Content-Type': 'application/json' } : {}),
        ...(token ? { Authorization: `Bearer ${token}` } : {}),
        ...options.headers,
      };

      const res = await fetch(`${API_BASE}${endpoint}`, {
        ...options,
        headers,
      });

      const data = await res.json();
      if (!res.ok || !data.success) {
        throw new Error(data.error?.message || 'API operation failed');
      }
      return data.data;
    } catch (err) {
      setErrorMsg(err.message);
      throw err;
    } finally {
      setLoading(false);
    }
  };

  // Check login session on mount
  useEffect(() => {
    if (token) {
      loadDashboard();
    }
  }, [token]);

  // Load Dashboard Data. Manual refresh gets clear inline feedback.
  const loadDashboard = async (showRefreshFeedback = false) => {
    if (showRefreshFeedback) {
      setDashboardRefreshState('refreshing');
    }
    try {
      const data = await apiCall('/admin/dashboard');
      setMetrics(data);
      if (showRefreshFeedback) {
        setDashboardRefreshState('updated');
      }
    } catch (e) {
      if (showRefreshFeedback) {
        setDashboardRefreshState('idle');
      }
      if (e.message.includes('expired') || e.message.includes('auth')) {
        handleLogout();
      }
    }
  };

  // Users search: backend supports name, email, mobile number, state, and Google subject.
  const handleUserSearch = (e) => {
    if (e) e.preventDefault();
    setUserPage(1);
    setUserSearch(userSearchInput.trim());
  };

  const clearUserSearch = () => {
    setUserSearchInput('');
    setUserSearch('');
    setUserPage(1);
  };

  // Load Users
  const loadUsers = async () => {
    try {
      const q = new URLSearchParams({
        page: userPage,
        limit: 25,
        ...(userSearch ? { search: userSearch } : {}),
        ...(userStatusFilter ? { status: userStatusFilter } : {}),
      });
      const data = await apiCall(`/admin/users?${q.toString()}`);
      setUsersData(data);
    } catch (e) {}
  };

  // Load Plans
  const loadPlans = async () => {
    try {
      const data = await apiCall('/admin/plans');
      setPlans(data);
    } catch (e) {}
  };

  const handlePaymentSearch = (e) => {
    if (e) e.preventDefault();
    setPaymentPage(1);
    setPaymentSearch(paymentSearchInput.trim());
  };

  const clearPaymentSearch = () => {
    setPaymentSearchInput('');
    setPaymentSearch('');
    setPaymentPage(1);
  };

  // Load Payments
  const loadPayments = async () => {
    try {
      const q = new URLSearchParams({
        page: paymentPage,
        limit: 25,
        archived: showArchivedPayments ? 'true' : 'false',
        ...(paymentStatusFilter ? { status: paymentStatusFilter } : {}),
        ...(paymentSearch ? { search: paymentSearch } : {}),
      });
      const data = await apiCall(`/admin/payments?${q.toString()}`);
      setPaymentsData(data);
    } catch (e) {}
  };

  // Load the current payment mode used by Payment Ledger actions.
  const loadPaymentMode = async () => {
    try {
      const cfg = await apiCall('/app-config');
      setAppConfig((prev) => prev ? { ...prev, ...cfg } : cfg);
    } catch (e) {}
  };

  // Load Config and manually published Telegram APK release history.
  const loadConfig = async () => {
    try {
      const [cfg, flags, versionData] = await Promise.all([
        apiCall('/app-config'),
        apiCall('/admin/feature-flags'),
        apiCall('/admin/app-versions'),
      ]);
      setAppConfig(cfg);
      setFeatureFlags(flags);
      setAppVersions(versionData?.releases || []);
    } catch (e) {}
  };

  // Load Announcements
  const loadAnnouncements = async () => {
    try {
      const data = await apiCall('/admin/announcements');
      setAnnouncements(data);
    } catch (e) {}
  };

  // Load Audit Logs
  const loadAuditLogs = async () => {
    try {
      const q = new URLSearchParams({
        page: auditPage,
        limit: 25,
      });
      const data = await apiCall(`/admin/audit-logs?${q.toString()}`);
      setAuditLogs(data);
    } catch (e) {}
  };

  // Switch Tabs
  useEffect(() => {
    if (!token) return;
    if (activeTab === 'dashboard') loadDashboard();
    if (activeTab === 'users') loadUsers();
    if (activeTab === 'plans') loadPlans();
    if (activeTab === 'payments') {
      loadPayments();
      loadPaymentMode();
    }
    if (activeTab === 'config') loadConfig();
    if (activeTab === 'announcements') loadAnnouncements();
    if (activeTab === 'audit') loadAuditLogs();
  }, [activeTab, userPage, userSearch, userStatusFilter, paymentStatusFilter, paymentSearch, showArchivedPayments, paymentPage, auditPage, token]);

  // Handle Login
  const handleLogin = async (e) => {
    e.preventDefault();
    try {
      const data = await apiCall('/admin/auth/login', {
        method: 'POST',
        body: JSON.stringify({ email: loginEmail, password: loginPassword }),
      });
      setToken(data.token);
      setAdmin(data.admin);
      localStorage.setItem('rb_admin_token', data.token);
      if (data.admin.mustChangePassword) {
        setShowPasswordChangeModal(true);
      }
      loadDashboard();
    } catch (e) {}
  };

  // Handle Logout
  const handleLogout = () => {
    setToken('');
    setAdmin(null);
    localStorage.removeItem('rb_admin_token');
    navigateAdminTab('dashboard', { replace: true });
  };

  // Handle Password Change
  const handleChangePassword = async (e) => {
    e.preventDefault();
    try {
      await apiCall('/admin/auth/change-password', {
        method: 'POST',
        body: JSON.stringify({ currentPassword: currPassword, newPassword: newPassword }),
      });
      setShowPasswordChangeModal(false);
      setSuccessMsg('Admin password successfully updated!');
    } catch (e) {}
  };

  // Handle User Status Update (Lock / Unlock / Disable)
  const handleUserStatusUpdate = async (userId, newStatus, reason = 'Admin account status update') => {
    try {
      await apiCall(`/admin/users/${userId}/status`, {
        method: 'PATCH',
        body: JSON.stringify({ status: newStatus, reason }),
      });
      setActionModal(null);
      setActionReason('');
      setSuccessMsg(`User status updated to ${newStatus}`);
      loadUsers();
      if (selectedUser) {
        const updated = await apiCall(`/admin/users/${userId}`);
        setSelectedUser(updated);
      }
    } catch (e) {}
  };

  // Handle Device Reset
  const handleDeviceReset = async (userId, reason = 'Admin reset device binding') => {
    try {
      await apiCall(`/admin/users/${userId}/reset-device`, {
        method: 'POST',
        body: JSON.stringify({ reason }),
      });
      setActionModal(null);
      setActionReason('');
      setSuccessMsg('User device bindings have been successfully reset.');
      loadUsers();
      if (selectedUser) {
        const updated = await apiCall(`/admin/users/${userId}`);
        setSelectedUser(updated);
      }
    } catch (e) {}
  };

  // Handle Membership Grant
  const handleGrantMembership = async (userId, reason = 'Admin membership grant') => {
    try {
      await apiCall(`/admin/users/${userId}/grant-membership`, {
        method: 'POST',
        body: JSON.stringify({ durationDays: actionDays, reason, source: 'ADMIN' }),
      });
      setActionModal(null);
      setActionReason('');
      setSuccessMsg(`Granted +${actionDays} days membership extension!`);
      loadUsers();
      if (selectedUser) {
        const updated = await apiCall(`/admin/users/${userId}`);
        setSelectedUser(updated);
      }
    } catch (e) {}
  };

  // Handle Grant Lifetime Free Membership
  const handleGrantLifetimeFree = async (userId, reason = 'Admin granted Free User access') => {
    try {
      await apiCall(`/admin/users/${userId}/grant-lifetime-free`, {
        method: 'POST',
        body: JSON.stringify({ reason }),
      });
      setActionModal(null);
      setActionReason('');
      setSuccessMsg('Free User status successfully granted! Membership is ACTIVE with no expiry date.');
      loadUsers();
      if (selectedUser) {
        const updated = await apiCall(`/admin/users/${userId}`);
        setSelectedUser(updated);
      }
    } catch (e) {}
  };

  // Handle Revoke Lifetime Free Membership
  const handleRevokeLifetimeFree = async (userId, reason = 'Admin revoked Free User access') => {
    try {
      await apiCall(`/admin/users/${userId}/revoke-lifetime-free`, {
        method: 'POST',
        body: JSON.stringify({ reason }),
      });
      setActionModal(null);
      setActionReason('');
      setSuccessMsg('Free User status successfully revoked.');
      loadUsers();
      if (selectedUser) {
        const updated = await apiCall(`/admin/users/${userId}`);
        setSelectedUser(updated);
      }
    } catch (e) {}
  };

  // Handle Recheck Payment
  const handleRecheckPayment = async (orderId) => {
    try {
      const res = await apiCall(`/admin/payments/${orderId}/recheck`, { method: 'POST' });
      setSuccessMsg(`Gateway status: ${res.status}`);
      loadPayments();
    } catch (e) {}
  };

  // Handle Manual UPI Payment Approval
  const handleApprovePayment = async (orderId, currentUtr) => {
    const cleanUtr = (currentUtr || '').trim();
    if (!cleanUtr) {
      setErrorMsg('UTR is missing. Wait for the customer to submit payment details, then refresh the ledger.');
      return;
    }
    try {
      await apiCall(`/admin/payments/${orderId}/approve`, {
        method: 'POST',
        body: JSON.stringify({
          utr: cleanUtr,
          reason: 'Admin approved verified UPI transaction',
        }),
      });
      setSuccessMsg(`Order ${formatDisplayOrderId(orderId)} successfully approved and membership activated!`);
      loadPayments();
      loadDashboard();
    } catch (e) {}
  };

  // Quick Approve Membership for Pending User
  const handleOpenApproveModal = (user) => {
    if (!user || !user.pendingPayment || !user.pendingPayment.orderId || !user.pendingPayment.utr || !user.pendingPayment.utr.trim()) {
      setErrorMsg(`No valid pending transaction or UTR found for ${user?.name || user?.email || 'this driver'}. Cannot activate membership.`);
      return;
    }
    setActionModal({ type: 'approve_membership', data: user });
  };

  const handleConfirmApproveMembership = async (user) => {
    if (!user || !user.pendingPayment || !user.pendingPayment.orderId) {
      setErrorMsg('No valid pending transaction found for this user.');
      setActionModal(null);
      return;
    }
    const orderId = user.pendingPayment.orderId;
    const utr = (user.pendingPayment.utr || '').trim();
    if (!utr) {
      setErrorMsg('No valid UTR found for this pending payment.');
      setActionModal(null);
      return;
    }
    setLoading(true);
    setErrorMsg('');
    try {
      await apiCall(`/admin/payments/${orderId}/approve`, {
        method: 'POST',
        body: JSON.stringify({
          utr: utr,
          reason: `Admin quick approval for ${user.name || user.email}`,
        }),
      });
      setSuccessMsg(`Membership successfully approved and activated for ${user.name || user.email} (${user.pendingPayment.planName})!`);
      setActionModal(null);
      await loadUsers();
      loadPayments();
      loadDashboard();
      if (selectedUser && selectedUser.id === user.id) {
        const updatedDetails = await apiCall(`/admin/users/${user.id}`);
        setSelectedUser(updatedDetails);
      }
    } catch (err) {
      setErrorMsg(err.message || 'Failed to approve membership');
    } finally {
      setLoading(false);
    }
  };

  // Recovery fetches the latest enabled plan catalog independently of the Plans tab.
  const loadRecoveryPlans = async () => {
    setRecoveryPlansLoading(true);
    setRecoveryPlansError('');
    setRecoveryPlans([]);
    setRecoveryPlanId('');
    try {
      const catalog = await apiCall('/admin/plans', { cache: 'no-store' });
      if (!Array.isArray(catalog)) throw new Error('Invalid membership plan response.');
      const enabled = window.RideBossAdminRecovery.activeRecoveryPlans(catalog);
      setRecoveryPlans(enabled);
      // Never preselect a customer's purchase during manual recovery.
      if (!enabled.length) setRecoveryPlansError('No enabled paid plans are available. Review Membership Plans.');
    } catch (err) {
      setRecoveryPlansError('Could not load live plans. Check the connection and retry.');
    } finally {
      setRecoveryPlansLoading(false);
    }
  };

  // Open Recovery Modal for already-paid user with missing payment row
  const handleOpenActivatePaidPlanModal = (user) => {
    setRecoveryUtr('');
    setRecoveryNote('');
    setErrorMsg('');
    setActionModal({ type: 'activate_paid_plan', data: user });
    loadRecoveryPlans();
  };

  // Confirm and execute Recovery Membership Grant
  const handleConfirmActivatePaidPlan = async (user) => {
    if (!user || !user.id) return;
    const cleanUtr = (recoveryUtr || '').trim();
    if (!cleanUtr) {
      setErrorMsg('UTR / Transaction ID is required to activate an already-paid customer.');
      return;
    }
    const selectedPlan = recoveryPlans.find((plan) => plan.id === recoveryPlanId);
    if (recoveryPlansLoading || !selectedPlan) {
      setErrorMsg('Select an enabled paid plan after the current catalog loads.');
      return;
    }

    setLoading(true);
    setErrorMsg('');
    try {
      // Do not grant a plan when the name, duration, enabled state or price changed.
      const catalog = await apiCall('/admin/plans', { cache: 'no-store' });
      if (!Array.isArray(catalog)) throw new Error('Invalid membership plan response.');
      const enabled = window.RideBossAdminRecovery.activeRecoveryPlans(catalog);
      const livePlan = enabled.find((plan) => plan.id === recoveryPlanId);
      if (!livePlan || livePlan.durationDays !== selectedPlan.durationDays ||
          livePlan.pricePaise !== selectedPlan.pricePaise || livePlan.name !== selectedPlan.name) {
        setRecoveryPlans(enabled);
        setRecoveryPlanId('');
        setRecoveryPlansError('Plans changed. Reopen recovery and select the purchased plan again.');
        throw new Error('Membership plan changed. No access was granted.');
      }

      const reasonParts = [
        `Manual paid-plan recovery: ${livePlan.name} (${livePlan.durationDays} Days)`,
        `₹${(livePlan.pricePaise / 100).toFixed(2)}`,
        `UTR: ${cleanUtr}`,
        'verified by Admin',
      ].join(' / ');
      const finalReason = recoveryNote.trim()
        ? `${reasonParts} — Note: ${recoveryNote.trim()}`
        : reasonParts;

      await apiCall(`/admin/users/${user.id}/grant-membership`, {
        method: 'POST',
        body: JSON.stringify({
          durationDays: livePlan.durationDays,
          reason: finalReason,
          source: 'ADMIN',
        }),
      });

      setSuccessMsg(`Paid membership activated successfully for ${user.name || user.email} (${livePlan.name}, UTR: ${cleanUtr})!`);
      setActionModal(null);
      await loadUsers();
      loadDashboard();
      if (selectedUser && selectedUser.id === user.id) {
        const updatedDetails = await apiCall(`/admin/users/${user.id}`);
        setSelectedUser(updatedDetails);
      }
    } catch (err) {
      setErrorMsg(err.message || 'Failed to activate paid plan');
    } finally {
      setLoading(false);
    }
  };

  // Payment actions use automatic audit reasons so Admin never has to type notes.
  const handleRejectPayment = async (orderId) => {
    if (!confirm('Reject this payment? The transaction will be marked FAILED.')) return;
    try {
      await apiCall(`/admin/payments/${orderId}/reject`, {
        method: 'POST',
        body: JSON.stringify({ reason: 'Admin rejected payment after verification review' }),
      });
      setSuccessMsg(`Order ${formatDisplayOrderId(orderId)} rejected.`);
      loadPayments();
      loadDashboard();
    } catch (e) {}
  };

  const handleArchivePayment = async (orderId) => {
    if (!confirm('Archive this transaction? Financial history will be preserved.')) return;
    try {
      await apiCall(`/admin/payments/${orderId}/archive`, {
        method: 'POST',
        body: JSON.stringify({ reason: 'Admin archived inactive Pending/Failed transaction' }),
      });
      setSuccessMsg(`Order ${formatDisplayOrderId(orderId)} archived. Financial history was preserved.`);
      setPaymentPage(1);
      loadPayments();
    } catch (e) {}
  };

  const handleRestoreArchivedPayment = async (orderId) => {
    if (!confirm('Restore this transaction to the current ledger?')) return;
    try {
      await apiCall(`/admin/payments/${orderId}/restore`, {
        method: 'POST',
        body: JSON.stringify({ reason: 'Admin restored archived transaction to current ledger' }),
      });
      setSuccessMsg(`Order ${formatDisplayOrderId(orderId)} restored to the normal ledger.`);
      setPaymentPage(1);
      loadPayments();
    } catch (e) {}
  };

  const reviewUserPayment = (user) => {
    const query = user?.pendingPayment?.displayOrderId || user?.pendingPayment?.orderId || displayDriverEmail(user);
    setPaymentSearchInput(query);
    setPaymentSearch(query);
    setPaymentStatusFilter('');
    setShowArchivedPayments(false);
    setPaymentPage(1);
    navigateAdminTab('payments');
  };

  const renderPaymentActions = (pm, mobile = false) => {
    const actionClass = mobile
      ? 'flex-1 min-w-[96px] px-3 py-2 text-xs font-bold rounded-xl'
      : 'px-2.5 py-1 text-xs font-bold rounded-lg transition';
    const isGatewayMode = appConfig?.paymentMode === 'PHONEPE';

    if (pm.isArchived) {
      return (
        <button
          onClick={() => handleRestoreArchivedPayment(pm.orderId)}
          className={`${actionClass} bg-blue-100 text-blue-800 border border-blue-200`}
        >
          Restore
        </button>
      );
    }

    if (pm.isMembershipApplied || pm.status === 'SUCCESS') {
      return <span className="text-xs font-semibold text-emerald-700">Complete</span>;
    }

    if (pm.status === 'FAILED' || pm.status === 'CANCELLED') {
      return (
        <button
          onClick={() => handleArchivePayment(pm.orderId)}
          className={`${actionClass} bg-stone-100 text-stone-700 border border-stone-200`}
        >
          Archive
        </button>
      );
    }

    if (pm.status === 'PENDING') {
      return (
        <div className={mobile ? 'flex flex-wrap flex-1 gap-2' : 'inline-flex flex-wrap justify-end gap-1.5'}>
          {pm.utr ? (
            <button
              onClick={() => handleApprovePayment(pm.orderId, pm.utr)}
              className={`${actionClass} bg-emerald-600 hover:bg-emerald-700 text-white`}
            >
              Approve UPI
            </button>
          ) : !isGatewayMode ? (
            <span className={`${actionClass} bg-amber-50 text-amber-800 border border-amber-200`}>
              Waiting for UTR
            </span>
          ) : null}

          {isGatewayMode && (
            <button
              onClick={() => handleRecheckPayment(pm.orderId)}
              className={`${actionClass} bg-lightSage text-darkForest border border-sageBorder`}
            >
              Check Gateway Status
            </button>
          )}

          <button
            onClick={() => handleRejectPayment(pm.orderId)}
            className={`${actionClass} bg-red-50 text-red-700 border border-red-100`}
          >
            Reject
          </button>

          <button
            onClick={() => handleArchivePayment(pm.orderId)}
            className={`${actionClass} bg-stone-100 text-stone-700 border border-stone-200`}
          >
            Archive
          </button>
        </div>
      );
    }

    return <span className="text-xs text-mutedText">No action needed</span>;
  };


  // Handle Ride Boss Engine Toggle
  const handleToggleEngine = async (nextState) => {
    setSuccessMsg('');
    setWarningMsg('');
    setErrorMsg('');
    try {
      const updatedConfig = { ...appConfig, engineEnabled: nextState };
      const saved = await apiCall('/admin/app-config', {
        method: 'PUT',
        body: JSON.stringify(updatedConfig),
      });
      const confirmedValue = (saved && saved.engineEnabled !== undefined) ? Boolean(saved.engineEnabled) : nextState;
      setAppConfig((prev) => ({ ...prev, ...saved, engineEnabled: confirmedValue }));
      if (confirmedValue) {
        setSuccessMsg('Ride Boss Engine is ON');
      } else {
        setWarningMsg('Ride Boss Engine is OFF');
      }
    } catch (err) {
      setErrorMsg('Unable to update Ride Boss Engine. Please try again.');
      loadConfig();
    }
  };

  // Handle App Config Save
  const handleSaveAppConfig = async (e) => {
    e.preventDefault();
    setSuccessMsg('');
    setWarningMsg('');
    setErrorMsg('');
    try {
      const saved = await apiCall('/admin/app-config', {
        method: 'PUT',
        body: JSON.stringify(appConfig),
      });
      const confirmedValue = (saved && saved.engineEnabled !== undefined) ? Boolean(saved.engineEnabled) : (appConfig?.engineEnabled !== false);
      setAppConfig((prev) => ({ ...prev, ...saved, engineEnabled: confirmedValue }));
      if (confirmedValue) {
        setSuccessMsg('Ride Boss Engine is ON');
      } else {
        setWarningMsg('Ride Boss Engine is OFF');
      }
    } catch (e) {
      setErrorMsg('Unable to update Ride Boss Engine. Please try again.');
      loadConfig();
    }
  };

  // Publish metadata only after the signed APK has already been uploaded manually to Telegram.
  const handlePublishAppVersion = async (e) => {
    e.preventDefault();
    setSuccessMsg('');
    setWarningMsg('');
    setErrorMsg('');

    const versionCode = Number(releaseForm.versionCode);
    const versionName = releaseForm.versionName.trim();
    if (!Number.isSafeInteger(versionCode) || versionCode <= 0 || !versionName) {
      setErrorMsg('Enter the exact positive APK version code and version name.');
      return;
    }
    if (!window.confirm(
      `Publish Ride Boss v${versionName} (code ${versionCode}) as the current update notice? Upload the signed APK to @RideBossOfficial first. This does not force-update or block older app versions.`
    )) return;

    setReleasePublishing(true);
    try {
      const published = await apiCall('/admin/app-versions/publish', {
        method: 'POST',
        body: JSON.stringify({
          versionCode,
          versionName,
          releaseNotes: releaseForm.releaseNotes,
        }),
      });
      await loadConfig();
      setReleaseForm({ versionCode: '', versionName: '', releaseNotes: '' });
      setSuccessMsg(`Telegram update notice published for Ride Boss v${published.versionName} (code ${published.versionCode}). No APK was uploaded by the system.`);
    } catch (err) {
      setErrorMsg(err.message || 'Unable to publish the Telegram update notice.');
    } finally {
      setReleasePublishing(false);
    }
  };

  // Handle Feature Flag Toggle
  const handleToggleFlag = async (key, currentVal) => {
    try {
      await apiCall(`/admin/feature-flags/${key}/toggle`, {
        method: 'POST',
        body: JSON.stringify({ isEnabled: !currentVal }),
      });
      setFeatureFlags((prev) => prev.map((f) => (f.key === key ? { ...f, isEnabled: !currentVal } : f)));
      setSuccessMsg(`Feature flag '${key}' updated`);
    } catch (e) {}
  };

  // If not logged in, render Login Screen
  if (!token) {
    return (
      <div className="min-h-screen flex items-center justify-center bg-warmIvory p-4">
        <div className="max-w-md w-full bg-white rounded-2xl shadow-xl border border-sageBorder p-8">
          <div className="flex flex-col items-center mb-6">
            <img
              src="/admin-brand-icon.jpg"
              alt="Ride Boss"
              className="w-20 h-20 rounded-2xl object-cover shadow-md mb-3 border border-sageBorder"
            />
            <h1 className="text-2xl font-black text-darkForest">Ride Boss Admin</h1>
            <p className="text-sm text-mutedText mt-1">Authoritative Operations & Server Management</p>
          </div>

          {errorMsg && (
            <div className="mb-4 p-3 bg-red-50 border border-red-200 text-red-700 text-sm rounded-xl">
              {errorMsg}
            </div>
          )}

          <form onSubmit={handleLogin} className="space-y-4">
            <div>
              <label className="block text-xs font-bold uppercase tracking-wider text-mutedText mb-1">Admin Email</label>
              <input
                type="email"
                required
                value={loginEmail}
                onChange={(e) => setLoginEmail(e.target.value)}
                placeholder="admin@rideboss.app"
                className="w-full px-4 py-2.5 bg-lightSage border border-sageBorder rounded-xl text-primaryText focus:outline-none focus:ring-2 focus:ring-forest"
              />
            </div>

            <div>
              <label className="block text-xs font-bold uppercase tracking-wider text-mutedText mb-1">Admin Password</label>
              <input
                type="password"
                required
                value={loginPassword}
                onChange={(e) => setLoginPassword(e.target.value)}
                placeholder="••••••••••••"
                className="w-full px-4 py-2.5 bg-lightSage border border-sageBorder rounded-xl text-primaryText focus:outline-none focus:ring-2 focus:ring-forest"
              />
            </div>

            <button
              type="submit"
              disabled={loading}
              className="w-full py-3 bg-darkForest hover:bg-forest text-warmIvory font-bold rounded-xl shadow transition duration-150 disabled:opacity-50"
            >
              {loading ? 'Authenticating...' : 'Sign In to Admin Panel'}
            </button>
          </form>

          <div className="mt-6 text-center text-xs text-mutedText">
            Protected Console • Strict Server-Side Audit Active
          </div>
        </div>
      </div>
    );
  }

  return (
    <div className="min-h-screen flex flex-col bg-warmIvory text-primaryText antialiased">
      {/* Top Navigation Bar */}
      <header className="bg-darkForest text-warmIvory px-3 sm:px-6 py-3 flex items-center justify-between shadow-md sticky top-0 z-40">
        <div className="flex items-center space-x-2 sm:space-x-3">
          {/* Mobile Drawer Hamburger */}
          <button
            onClick={() => setIsMobileMenuOpen(!isMobileMenuOpen)}
            className="md:hidden p-1.5 rounded-lg bg-forest/80 hover:bg-forest text-warmIvory text-xl focus:outline-none"
            aria-label="Toggle Navigation Menu"
          >
            {isMobileMenuOpen ? '✕' : '☰'}
          </button>

          <button
            type="button"
            onClick={() => navigateAdminTab('dashboard')}
            className="flex items-center space-x-2 sm:space-x-3 rounded-xl focus:outline-none focus:ring-2 focus:ring-warmIvory/70 cursor-pointer"
            aria-label="Go to Ride Boss Admin Dashboard"
            title="Go to Dashboard"
          >
            <img
              src="/admin-brand-icon.jpg"
              alt="Ride Boss"
              className="w-9 h-9 sm:w-10 sm:h-10 rounded-xl object-cover shadow shrink-0 border border-forest"
            />
            <div className="flex flex-col sm:flex-row sm:items-center text-left">
              <span className="font-black text-base sm:text-lg tracking-tight leading-tight">Ride Boss</span>
              <span className="sm:ml-2 text-[10px] sm:text-xs bg-forest px-1.5 py-0.5 rounded text-warmIvory font-semibold uppercase tracking-wider w-fit">
                Admin
              </span>
            </div>
          </button>
        </div>

        <div className="flex items-center space-x-2 sm:space-x-3">
          <label className="sr-only" htmlFor="admin-theme-select">Admin theme</label>
          <select
            id="admin-theme-select"
            value={themePreference}
            onChange={(e) => setThemePreference(e.target.value)}
            className="text-xs bg-forest/80 hover:bg-forest text-warmIvory border border-forest px-2 py-1.5 rounded-lg font-semibold transition max-w-[88px] sm:max-w-none"
            title="Theme: Light, Dark, or System"
            aria-label="Admin theme"
          >
            <option value="system">System</option>
            <option value="light">Light</option>
            <option value="dark">Dark</option>
          </select>

          {/* PWA Install Button */}
          {!isStandalone && (
            <button
              onClick={handleInstallPwa}
              className="flex items-center space-x-1.5 text-xs bg-amber-500 hover:bg-amber-600 text-stone-950 font-black px-2.5 sm:px-3 py-1.5 rounded-lg shadow-sm transition active:scale-95 animate-pulse"
              title="Install Ride Boss Admin to Home Screen"
            >
              <span>📲</span>
              <span className="hidden sm:inline">Install App</span>
              <span className="sm:hidden">Install</span>
            </button>
          )}

          <button
            onClick={() => setShowPasswordChangeModal(true)}
            className="text-xs bg-forest/80 hover:bg-forest px-2.5 sm:px-3 py-1.5 rounded-lg text-warmIvory font-semibold transition hidden sm:inline"
          >
            Password
          </button>
          <button
            onClick={handleLogout}
            className="text-xs bg-red-700/80 hover:bg-red-700 px-2.5 sm:px-3 py-1.5 rounded-lg text-warmIvory font-bold transition"
          >
            Sign Out
          </button>
        </div>
      </header>

      {/* Toast Notifications */}
      {successMsg && (
        <div className="bg-emerald-700 text-white px-4 sm:px-6 py-2.5 text-xs sm:text-sm font-semibold flex items-center justify-between animate-fadeIn z-30 shadow-sm">
          <span>✓ {successMsg}</span>
          <button onClick={() => setSuccessMsg('')} className="font-bold p-1 hover:opacity-80">✕</button>
        </div>
      )}
      {warningMsg && (
        <div className="bg-amber-600 text-white px-4 sm:px-6 py-2.5 text-xs sm:text-sm font-semibold flex items-center justify-between animate-fadeIn z-30 shadow-sm">
          <span>⚠ {warningMsg}</span>
          <button onClick={() => setWarningMsg('')} className="font-bold p-1 hover:opacity-80">✕</button>
        </div>
      )}
      {errorMsg && (
        <div className="bg-red-700 text-white px-4 sm:px-6 py-2.5 text-xs sm:text-sm font-semibold flex items-center justify-between animate-fadeIn z-30 shadow-sm">
          <span>⚠ {errorMsg}</span>
          <button onClick={() => setErrorMsg('')} className="font-bold p-1 hover:opacity-80">✕</button>
        </div>
      )}

      {/* Main Layout: Desktop Sidebar & Mobile Drawer + Content */}
      <div className="flex flex-1 overflow-hidden relative">
        {/* Desktop Navigation Sidebar */}
        <aside className="hidden md:flex w-64 bg-lightSage border-r border-sageBorder p-4 flex-col justify-between shrink-0 custom-scroll overflow-y-auto">
          <nav className="space-y-1">
            {[
              { id: 'dashboard', label: 'Dashboard', icon: '📊' },
              { id: 'users', label: 'Users & Drivers', icon: '👥' },
              { id: 'plans', label: 'Membership Plans', icon: '🏷️' },
              { id: 'payments', label: 'Payment Ledger', icon: '💳' },
              { id: 'config', label: 'App Configuration', icon: '⚙️' },
              { id: 'flags', label: 'Feature Flags', icon: '🚩' },
              { id: 'announcements', label: 'Announcements', icon: '📢' },
              { id: 'audit', label: 'Audit Logs', icon: '📜' },
            ].map((tab) => (
              <button
                key={tab.id}
                onClick={() => navigateAdminTab(tab.id)}
                className={`w-full flex items-center space-x-3 px-3.5 py-2.5 rounded-xl text-sm font-semibold transition ${
                  activeTab === tab.id
                    ? 'bg-darkForest text-warmIvory shadow'
                    : 'text-primaryText hover:bg-sageBorder/50'
                }`}
              >
                <span>{tab.icon}</span>
                <span>{tab.label}</span>
              </button>
            ))}
          </nav>

          <div className="space-y-3 pt-4 border-t border-sageBorder text-xs text-mutedText">
            {!isStandalone && (
              <button
                onClick={handleInstallPwa}
                className="w-full flex items-center justify-center space-x-2 py-2 bg-forest text-warmIvory font-bold rounded-xl shadow-sm text-xs"
              >
                <span>📲</span>
                <span>Add to Home Screen</span>
              </button>
            )}
            <div className="space-y-1">
              <p className="font-bold text-darkForest">UPI: BHARATPE2U0J0T1J8G45363@unitype</p>
              <p>Authority: Server Verified (PWA 2.1)</p>
            </div>
          </div>
        </aside>

        {/* Mobile Slide-Over Navigation Drawer */}
        {isMobileMenuOpen && (
          <div className="fixed inset-0 z-50 md:hidden flex">
            {/* Backdrop */}
            <div
              className="fixed inset-0 bg-black/50 transition-opacity"
              onClick={() => setIsMobileMenuOpen(false)}
            />
            {/* Drawer Content */}
            <div className="relative w-4/5 max-w-xs bg-lightSage h-full shadow-2xl p-4 flex flex-col justify-between overflow-y-auto custom-scroll z-10 border-r border-sageBorder">
              <div className="space-y-4">
                <div className="flex items-center justify-between pb-3 border-b border-sageBorder">
                  <div className="flex items-center space-x-2">
                    <img
                      src="/admin-brand-icon.jpg"
                      alt="Ride Boss"
                      className="w-9 h-9 rounded-xl object-cover shadow border border-sageBorder"
                    />
                    <span className="font-black text-darkForest">Ride Boss Admin</span>
                  </div>
                  <button
                    onClick={() => setIsMobileMenuOpen(false)}
                    className="p-1 rounded-lg text-primaryText font-bold"
                  >
                    ✕
                  </button>
                </div>

                <nav className="space-y-1.5">
                  {[
                    { id: 'dashboard', label: 'Dashboard', icon: '📊' },
                    { id: 'users', label: 'Users & Drivers', icon: '👥' },
                    { id: 'plans', label: 'Membership Plans', icon: '🏷️' },
                    { id: 'payments', label: 'Payment Ledger', icon: '💳' },
                    { id: 'config', label: 'App Configuration', icon: '⚙️' },
                    { id: 'flags', label: 'Feature Flags', icon: '🚩' },
                    { id: 'announcements', label: 'Announcements', icon: '📢' },
                    { id: 'audit', label: 'Audit Logs', icon: '📜' },
                  ].map((tab) => (
                    <button
                      key={tab.id}
                      onClick={() => {
                        navigateAdminTab(tab.id);
                        setIsMobileMenuOpen(false);
                      }}
                      className={`w-full flex items-center space-x-3 px-3.5 py-3 rounded-xl text-sm font-bold transition ${
                        activeTab === tab.id
                          ? 'bg-darkForest text-warmIvory shadow'
                          : 'text-primaryText hover:bg-sageBorder/50'
                      }`}
                    >
                      <span className="text-base">{tab.icon}</span>
                      <span>{tab.label}</span>
                    </button>
                  ))}
                </nav>
              </div>

              <div className="pt-4 border-t border-sageBorder space-y-2 text-xs">
                {!isStandalone && (
                  <button
                    onClick={() => {
                      setIsMobileMenuOpen(false);
                      handleInstallPwa();
                    }}
                    className="w-full py-2.5 bg-amber-500 hover:bg-amber-600 text-stone-950 font-black rounded-xl shadow text-center"
                  >
                    📲 Add to Home Screen
                  </button>
                )}
                <button
                  onClick={() => {
                    setIsMobileMenuOpen(false);
                    setShowPasswordChangeModal(true);
                  }}
                  className="w-full py-2 bg-lightSage hover:bg-sageBorder text-darkForest font-bold rounded-xl border border-sageBorder"
                >
                  Change Password
                </button>
                <button
                  onClick={() => {
                    setIsMobileMenuOpen(false);
                    handleLogout();
                  }}
                  className="w-full py-2 bg-red-100 hover:bg-red-200 text-red-700 font-bold rounded-xl"
                >
                  Sign Out
                </button>
              </div>
            </div>
          </div>
        )}

        {/* Content Pane */}
        <main className="flex-1 min-w-0 p-3 sm:p-5 md:p-6 overflow-y-auto overflow-x-hidden custom-scroll">
          {/* Mobile Quick-Access Tabs: show every admin section without horizontal clipping */}
          <div className="md:hidden grid grid-cols-4 gap-2 pb-2 mb-3 w-full">
            {[
              { id: 'dashboard', label: 'Dashboard', icon: '📊' },
              { id: 'users', label: 'Drivers', icon: '👥' },
              { id: 'payments', label: 'Payments', icon: '💳' },
              { id: 'plans', label: 'Plans', icon: '🏷️' },
              { id: 'config', label: 'Config', icon: '⚙️' },
              { id: 'announcements', label: 'Announce', icon: '📢' },
              { id: 'flags', label: 'Flags', icon: '🚩' },
              { id: 'audit', label: 'Audit', icon: '📜' },
            ].map((t) => (
              <button
                key={t.id}
                onClick={() => navigateAdminTab(t.id)}
                className={`min-w-0 px-1 py-2 rounded-xl font-bold transition flex flex-col items-center justify-center gap-0.5 ${
                  activeTab === t.id
                    ? 'bg-darkForest text-warmIvory shadow-sm'
                    : 'bg-white text-primaryText border border-sageBorder'
                }`}
              >
                <span className="text-base leading-none">{t.icon}</span>
                <span className="text-[10px] leading-tight text-center truncate w-full">{t.label}</span>
              </button>
            ))}
          </div>

          {/* TAB: DASHBOARD */}
          {activeTab === 'dashboard' && metrics && (
            <div className="space-y-6">
              <div className="flex items-center justify-between">
                <div>
                  <h2 className="text-2xl font-black text-darkForest">System Overview</h2>
                  <p className="text-sm text-mutedText">Real database metrics • Authoritative Server Status</p>
                </div>
                <button
                  onClick={() => loadDashboard(true)}
                  disabled={dashboardRefreshState === 'refreshing'}
                  className="px-4 py-2 bg-lightSage hover:bg-sageBorder disabled:opacity-60 disabled:cursor-wait text-darkForest font-bold rounded-xl text-sm border border-sageBorder"
                >
                  {dashboardRefreshState === 'refreshing'
                    ? 'Refreshing…'
                    : dashboardRefreshState === 'updated'
                      ? '✓ Updated just now'
                      : '↻ Refresh Dashboard'}
                </button>
              </div>

              {/* Metrics Grid */}
              <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-4 gap-4">
                <div className="bg-white p-5 rounded-2xl border border-sageBorder shadow-sm">
                  <div className="text-xs font-bold text-mutedText uppercase tracking-wider">Total Registered Users</div>
                  <div className="text-3xl font-black text-darkForest mt-2">{metrics.users.total}</div>
                  <div className="text-xs text-emerald-700 font-semibold mt-1">{metrics.users.active} Active Accounts</div>
                </div>

                <div className="bg-white p-5 rounded-2xl border border-sageBorder shadow-sm">
                  <div className="text-xs font-bold text-mutedText uppercase tracking-wider">Active Memberships</div>
                  <div className="text-3xl font-black text-forest mt-2">{metrics.memberships.activeCount}</div>
                  <div className="text-xs text-mutedText font-semibold mt-1">Unlocked Android Client Access</div>
                </div>

                <div className="bg-white p-5 rounded-2xl border border-sageBorder shadow-sm">
                  <div className="text-xs font-bold text-mutedText uppercase tracking-wider">Today's Revenue</div>
                  <div className="text-3xl font-black text-emerald-800 mt-2">₹{metrics.payments.todayRevenueRupees}</div>
                  <div className="text-xs text-emerald-700 font-semibold mt-1">{metrics.payments.todaySuccessCount} successful orders today</div>
                </div>

                <div className="bg-white p-5 rounded-2xl border border-sageBorder shadow-sm">
                  <div className="text-xs font-bold text-mutedText uppercase tracking-wider">Authorized Devices</div>
                  <div className="text-3xl font-black text-darkForest mt-2">{metrics.devices.activeCount}</div>
                  <div className="text-xs text-mutedText font-semibold mt-1">Single-Device Bound</div>
                </div>
              </div>

              {/* Secondary Status Row */}
              <div className="grid grid-cols-1 md:grid-cols-3 gap-4">
                <div className="bg-white p-5 rounded-2xl border border-sageBorder shadow-sm">
                  <h3 className="text-sm font-bold text-darkForest uppercase tracking-wider mb-3">User Status Breakdown</h3>
                  <div className="space-y-2 text-sm">
                    <div className="flex justify-between"><span>Active</span><span className="font-bold text-emerald-700">{metrics.users.active}</span></div>
                    <div className="flex justify-between"><span>Pending Payment</span><span className="font-bold text-amber-700">{metrics.users.pendingPayment}</span></div>
                    <div className="flex justify-between"><span>Expired</span><span className="font-bold text-stone-600">{metrics.users.expired}</span></div>
                    <div className="flex justify-between"><span>Locked</span><span className="font-bold text-rose-700">{metrics.users.locked}</span></div>
                  </div>
                </div>

                <div className="bg-white p-5 rounded-2xl border border-sageBorder shadow-sm">
                  <h3 className="text-sm font-bold text-darkForest uppercase tracking-wider mb-3">Payments Lifetime Ledger</h3>
                  <div className="space-y-2 text-sm">
                    <div className="flex justify-between"><span>Total Transactions</span><span className="font-bold">{metrics.payments.totalCount}</span></div>
                    <div className="flex justify-between"><span>Verified Success</span><span className="font-bold text-emerald-700">{metrics.payments.successCount}</span></div>
                    <div className="flex justify-between"><span>Pending / Processing</span><span className="font-bold text-amber-700">{metrics.payments.pendingCount}</span></div>
                    <div className="flex justify-between"><span>Failed / Cancelled</span><span className="font-bold text-red-700">{metrics.payments.failedCount}</span></div>
                  </div>
                </div>

                <div className="bg-white p-5 rounded-2xl border border-sageBorder shadow-sm">
                  <h3 className="text-sm font-bold text-darkForest uppercase tracking-wider mb-3">Live Remote Controls</h3>
                  <div className="space-y-2 text-sm">
                    <div className="flex justify-between items-center">
                      <span>Maintenance Mode:</span>
                      <StatusBadge status={metrics.system.maintenanceMode ? 'LOCKED' : 'ACTIVE'} />
                    </div>
                    <div className="flex justify-between">
                      <span>Min Android App Version:</span>
                      <span className="font-bold text-darkForest">v{metrics.system.minAppVersion}</span>
                    </div>
                    <div className="flex justify-between">
                      <span>Support Handle:</span>
                      <span className="font-bold text-forest">{metrics.system.telegramHandle}</span>
                    </div>
                  </div>
                </div>
              </div>
            </div>
          )}

          {/* TAB: USERS */}
          {activeTab === 'users' && (
            <div className="space-y-6">
              <div className="flex flex-col md:flex-row md:items-center justify-between gap-4">
                <div>
                  <h2 className="text-2xl font-black text-darkForest">Users & Drivers</h2>
                  <p className="text-sm text-mutedText">Account status, device authorizations & memberships</p>
                </div>

                <div className="w-full md:w-auto space-y-2">
                  <form onSubmit={handleUserSearch} className="flex flex-col sm:flex-row gap-2 sm:items-center">
                    <div className="flex items-stretch gap-2 flex-1">
                      <div className="relative flex-1 sm:w-72">
                        <input
                          type="search"
                          inputMode="search"
                          autoComplete="off"
                          placeholder="Mobile number, email or name..."
                          value={userSearchInput}
                          onChange={(e) => setUserSearchInput(e.target.value)}
                          className="px-4 py-3 pr-10 bg-white border border-sageBorder rounded-xl text-sm w-full focus:outline-none focus:ring-2 focus:ring-forest"
                          aria-label="Search users by name, mobile number, email, state or Google ID"
                        />
                        {userSearchInput && (
                          <button
                            type="button"
                            onClick={clearUserSearch}
                            className="absolute right-2.5 top-1/2 -translate-y-1/2 text-mutedText hover:text-darkForest font-bold px-1"
                            aria-label="Clear user search"
                          >
                            ✕
                          </button>
                        )}
                      </div>
                      <button
                        type="submit"
                        className="shrink-0 px-4 py-3 bg-darkForest text-warmIvory font-bold text-sm rounded-xl shadow-sm active:scale-95 transition"
                        aria-label="Search users"
                      >
                        🔎 <span className="hidden xs:inline">Search</span>
                      </button>
                    </div>
                    <select
                      value={userStatusFilter}
                      onChange={(e) => {
                        setUserStatusFilter(e.target.value);
                        setUserPage(1);
                      }}
                      className="px-3 py-3 bg-white border border-sageBorder rounded-xl text-sm font-semibold text-primaryText w-full sm:w-auto"
                    >
                      <option value="">All Statuses</option>
                      <option value="ACTIVE">ACTIVE</option>
                      <option value="PENDING_PAYMENT">PENDING_PAYMENT</option>
                      <option value="EXPIRED">EXPIRED</option>
                      <option value="LOCKED">LOCKED</option>
                      <option value="DISABLED">DISABLED</option>
                    </select>
                  </form>
                  <div className="text-[11px] text-mutedText">
                    Search works with driver name, mobile number, email ID, state, or Google account ID.
                    {userSearch && (
                      <button onClick={clearUserSearch} className="ml-2 font-bold text-forest underline">
                        Clear current search
                      </button>
                    )}
                  </div>
                </div>
              </div>

              <div className="flex items-center justify-between text-xs text-mutedText">
                <span>
                  {userSearch ? `${usersData.total} matching user${usersData.total === 1 ? '' : 's'}` : `${usersData.total} registered user${usersData.total === 1 ? '' : 's'}`}
                </span>
                {userSearch && <span className="font-semibold text-darkForest">Search: “{userSearch}”</span>}
              </div>

              {usersData.users.length === 0 && (
                <div className="bg-white border border-sageBorder rounded-2xl p-6 text-center shadow-sm">
                  <div className="text-2xl mb-2">🔎</div>
                  <div className="font-bold text-darkForest">No users found</div>
                  <div className="text-xs text-mutedText mt-1">Try another mobile number, email ID, name, or clear the status filter.</div>
                </div>
              )}

              {/* Users Table */}

              {/* Mobile Users Cards */}
              <div className="md:hidden space-y-3">
                {usersData.users.map((u) => (
                  <div key={u.id} className="bg-white rounded-2xl border border-sageBorder shadow-sm p-4 space-y-3">
                    <div className="flex items-start justify-between gap-3">
                      <div className="min-w-0">
                        <div className="font-black text-darkForest text-base truncate">{displayDriverName(u)}</div>
                        <div className="text-xs text-mutedText break-all">{displayDriverEmail(u)}</div>
                      </div>
                      <StatusBadge status={(u.accountStatus === 'PENDING_PAYMENT' || u.accountStatus === 'PAYMENT_PENDING') ? 'PENDING' : u.accountStatus} />
                    </div>

                    <div className="grid grid-cols-2 gap-3 text-xs">
                      <div className="bg-lightSage rounded-xl p-2.5">
                        <div className="text-[10px] uppercase font-bold text-mutedText">Mobile</div>
                        <div className="font-bold text-darkForest break-words">{u.mobileNumber || '—'}</div>
                        <div className="text-[11px] text-mutedText">{u.state || '—'}</div>
                      </div>
                      <div className="bg-lightSage rounded-xl p-2.5">
                        <div className="text-[10px] uppercase font-bold text-mutedText">Vehicle</div>
                        <div className="font-bold text-emerald-900">
                          {u.vehicleType === 'AUTO' || u.vehicleType === 'AUTO_RICKSHAW' ? '🛺 Auto' : (u.vehicleType === 'BIKE' ? '🏍️ Bike' : '🚗 Car')}
                        </div>
                      </div>
                      <div className="bg-lightSage rounded-xl p-2.5 col-span-2">
                        <div className="text-[10px] uppercase font-bold text-mutedText">Device Binding</div>
                        {u.authorizedDevice ? (
                          <div className="font-semibold text-emerald-800 break-words">
                            📱 {u.authorizedDevice.model || 'Android'} ({u.authorizedDevice.installationUuid.substring(0, 8)}...)
                          </div>
                        ) : (
                          <div className="text-stone-500 italic">No Device Bound</div>
                        )}
                      </div>
                      <div className="bg-lightSage rounded-xl p-2.5">
                        <div className="text-[10px] uppercase font-bold text-mutedText">Membership</div>
                        {<StatusBadge status={membershipDisplayStatus(u)} />}
                      </div>
                      <div className="bg-lightSage rounded-xl p-2.5">
                        <div className="text-[10px] uppercase font-bold text-mutedText">Expiry</div>
                        <div className="font-semibold text-darkForest">
                          {u.isLifetimeFree || u.membership?.isLifetime || u.membership?.status === 'LIFETIME_FREE'
                            ? 'No Expiry'
                            : u.membership?.expiryDate
                            ? formatAdminDate(u.membership.expiryDate)
                            : '—'}
                        </div>
                      </div>
                      <div className="bg-lightSage rounded-xl p-2.5 col-span-2">
                        <div className="text-[10px] uppercase font-bold text-mutedText">Free Trial</div>
                        {u.freeTrial?.claimed ? (
                          <div className={`font-bold ${u.freeTrial.active ? 'text-emerald-800' : 'text-stone-600'}`}>
                            {u.freeTrial.active ? 'FREE TRIAL ACTIVE' : 'FREE TRIAL USED'}
                            {u.freeTrial.expiresAt ? ` · Expires ${formatAdminDateTime(u.freeTrial.expiresAt)}` : ''}
                          </div>
                        ) : (
                          <div className="text-stone-500">Not used</div>
                        )}
                      </div>
                    </div>

                    {u.pendingPayment?.utr && (
                      <div className="text-[11px] text-emerald-800 font-mono font-bold bg-emerald-50 border border-emerald-200 rounded-lg px-2.5 py-2 break-all">
                        Pending UTR: {u.pendingPayment.utr}
                      </div>
                    )}

                    <div className="grid grid-cols-2 gap-2 pt-1">
                      {(u.accountStatus === 'PENDING_PAYMENT' || u.accountStatus === 'PAYMENT_PENDING') && u.pendingPayment && (
                        <button
                          onClick={() => reviewUserPayment(u)}
                          className="px-3 py-2 bg-emerald-600 text-white text-xs font-bold rounded-xl"
                        >
                          Review Payment
                        </button>
                      )}
                      <button
                        onClick={async () => {
                          const details = await apiCall(`/admin/users/${u.id}`);
                          setSelectedUser(details);
                        }}
                        className={`${(u.accountStatus === 'PENDING_PAYMENT' || u.accountStatus === 'PAYMENT_PENDING') ? '' : 'col-span-2'} px-3 py-2 bg-darkForest text-warmIvory text-xs font-bold rounded-xl`}
                      >
                        View Details
                      </button>
                    </div>
                  </div>
                ))}
              </div>

              {/* Desktop Users Table */}
              <div className="hidden md:block overflow-x-auto custom-scroll rounded-2xl border border-sageBorder shadow-sm bg-white">
                
                <table className="min-w-[1320px] w-full text-left text-sm">
                  <thead className="bg-lightSage text-darkForest text-xs font-bold uppercase tracking-wider border-b border-sageBorder">
                    <tr>
                      <th className="px-5 py-3.5">Driver</th>
                      <th className="px-5 py-3.5">Mobile & State</th>
                      <th className="px-5 py-3.5">Vehicle</th>
                      <th className="px-5 py-3.5">Account Status</th>
                      <th className="px-5 py-3.5">Device Binding</th>
                      <th className="px-5 py-3.5">Membership</th>
                      <th className="px-5 py-3.5">Free Trial</th>
                      <th className="px-5 py-3.5">Expiry Date</th>
                      <th className="px-5 py-3.5 text-right">Actions</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-sageBorder">
                    {usersData.users.map((u) => (
                      <tr key={u.id} className="hover:bg-warmIvory/60 transition">
                        <td className="px-5 py-3.5">
                          <div className="font-bold text-darkForest">{displayDriverName(u)}</div>
                          <div className="text-xs text-mutedText">{displayDriverEmail(u)}</div>
                        </td>
                        <td className="px-5 py-3.5">
                          <div className="font-semibold text-darkForest text-xs">{u.mobileNumber || '—'}</div>
                          <div className="text-[11px] text-mutedText">{u.state || '—'}</div>
                        </td>
                        <td className="px-5 py-3.5">
                          <span className="text-xs font-bold px-2 py-0.5 rounded bg-emerald-50 text-emerald-900 border border-emerald-200">
                            {u.vehicleType === 'AUTO' || u.vehicleType === 'AUTO_RICKSHAW' ? '🛺 Auto' : (u.vehicleType === 'BIKE' ? '🏍️ Bike' : '🚗 Car')}
                          </span>
                        </td>
                        <td className="px-5 py-3.5">
                          <StatusBadge status={(u.accountStatus === 'PENDING_PAYMENT' || u.accountStatus === 'PAYMENT_PENDING') ? 'PENDING' : u.accountStatus} />
                        </td>
                        <td className="px-5 py-3.5">
                          {u.authorizedDevice ? (
                            <span className="text-xs text-emerald-800 font-semibold bg-emerald-50 px-2 py-1 rounded-md border border-emerald-200">
                              📱 {u.authorizedDevice.model || 'Android'} ({u.authorizedDevice.installationUuid.substring(0, 8)}...)
                            </span>
                          ) : (
                            <span className="text-xs text-stone-500 font-medium italic">No Device Bound</span>
                          )}
                        </td>
                        <td className="px-5 py-3.5 whitespace-nowrap">
                          {<StatusBadge status={membershipDisplayStatus(u)} />}
                        </td>
                        <td className="px-5 py-3.5 text-xs whitespace-nowrap">
                          {u.freeTrial?.claimed ? (
                            <span className={`font-bold px-2 py-1 rounded-md border ${u.freeTrial.active ? 'bg-emerald-50 text-emerald-800 border-emerald-200' : 'bg-stone-100 text-stone-600 border-stone-200'}`}>
                              {u.freeTrial.active ? 'FREE TRIAL ACTIVE' : 'FREE TRIAL USED'}
                            </span>
                          ) : (
                            <span className="text-stone-400">—</span>
                          )}
                        </td>
                        <td className="px-5 py-3.5 text-xs text-mutedText whitespace-nowrap">
                          {u.isLifetimeFree || u.membership?.isLifetime || u.membership?.status === 'LIFETIME_FREE' ? (
                            <span className="font-bold text-emerald-800">No Expiry</span>
                          ) : u.membership?.expiryDate ? (
                            formatAdminDate(u.membership.expiryDate)
                          ) : (
                            '—'
                          )}
                        </td>
                        <td className="px-5 py-3.5 text-right space-x-2 whitespace-nowrap">
                          {(u.accountStatus === 'PENDING_PAYMENT' || u.accountStatus === 'PAYMENT_PENDING') && u.pendingPayment && (
                            <button
                              onClick={() => reviewUserPayment(u)}
                              className="px-3 py-1.5 bg-emerald-600 hover:bg-emerald-700 text-white text-xs font-bold rounded-lg transition"
                            >
                              Review Payment
                            </button>
                          )}
                          <button
                            onClick={async () => {
                              const details = await apiCall(`/admin/users/${u.id}`);
                              setSelectedUser(details);
                            }}
                            className="px-3 py-1.5 bg-lightSage hover:bg-sageBorder text-darkForest text-xs font-bold rounded-lg transition"
                          >
                            View Details
                          </button>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>

              <div className="bg-white rounded-2xl border border-sageBorder shadow-sm p-4 flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3">
                <div className="text-xs sm:text-sm text-mutedText font-medium">
                  Showing {usersData.total === 0 ? 0 : (((usersData.page || userPage) - 1) * (usersData.limit || 25)) + 1}
                  {'–'}
                  {Math.min((usersData.page || userPage) * (usersData.limit || 25), usersData.total || 0)}
                  {' of '}
                  {usersData.total || 0} users
                </div>

                <div className="flex items-center gap-2">
                  <button
                    type="button"
                    onClick={() => setUserPage((p) => Math.max(1, p - 1))}
                    disabled={userPage <= 1}
                    className="px-3 py-2 rounded-xl border border-sageBorder bg-lightSage text-darkForest text-xs sm:text-sm font-bold disabled:opacity-40 disabled:cursor-not-allowed"
                  >
                    Previous
                  </button>

                  <span className="px-2 text-xs sm:text-sm font-bold text-darkForest whitespace-nowrap">
                    Page {usersData.page || userPage} of {Math.max(1, usersData.totalPages || 1)}
                  </span>

                  <button
                    type="button"
                    onClick={() => setUserPage((p) => Math.min(Math.max(1, usersData.totalPages || 1), p + 1))}
                    disabled={userPage >= Math.max(1, usersData.totalPages || 1)}
                    className="px-3 py-2 rounded-xl border border-sageBorder bg-lightSage text-darkForest text-xs sm:text-sm font-bold disabled:opacity-40 disabled:cursor-not-allowed"
                  >
                    Next
                  </button>
                </div>
              </div>
            </div>
          )}

          {/* TAB: MEMBERSHIP PLANS */}
          {activeTab === 'plans' && (
            <div className="space-y-6">
              <div className="flex items-center justify-between">
                <div>
                  <h2 className="text-2xl font-black text-darkForest">Membership Plans</h2>
                  <p className="text-sm text-mutedText">Live plans served dynamically to the Android app</p>
                </div>
                <button
                  onClick={() => {
                    setActionPlanForm({ name: '', priceRupees: 79, durationDays: 3, displayOrder: Math.max(0, ...plans.map(p => Number.isSafeInteger(p.displayOrder) ? p.displayOrder : 0)) + 1, isEnabled: true });
                    setActionModal({ type: 'create_plan' });
                  }}
                  className="px-4 py-2 bg-darkForest hover:bg-forest text-warmIvory font-bold rounded-xl text-sm shadow"
                >
                  + Add New Plan
                </button>
              </div>

              <div className="grid grid-cols-1 md:grid-cols-3 gap-6">
                {plans.map((p) => (
                  <div key={p.id} className="bg-white rounded-2xl border border-sageBorder p-6 shadow-sm flex flex-col justify-between">
                    <div>
                      <div className="flex justify-between items-start">
                        <h3 className="text-xl font-black text-darkForest">{p.name}</h3>
                        <StatusBadge status={p.isEnabled ? 'ACTIVE' : 'DISABLED'} />
                      </div>
                      <div className="text-3xl font-black text-emerald-800 mt-4">
                        ₹{p.pricePaise / 100}
                      </div>
                      <p className="text-sm text-mutedText mt-1">
                        Duration: <strong>{p.durationDays} Days</strong>
                      </p>
                      <p className="text-xs text-stone-500 mt-1">Display Order: {p.displayOrder}</p>
                    </div>

                    <div className="mt-6 pt-4 border-t border-sageBorder flex justify-end space-x-2">
                      <button
                        onClick={() => {
                          setActionPlanForm({
                            id: p.id,
                            name: p.name,
                            priceRupees: p.pricePaise / 100,
                            durationDays: p.durationDays,
                            displayOrder: p.displayOrder,
                            isEnabled: p.isEnabled,
                          });
                          setActionModal({ type: 'edit_plan', data: p });
                        }}
                        className="px-3.5 py-1.5 bg-lightSage hover:bg-sageBorder text-darkForest font-bold text-xs rounded-lg"
                      >
                        Edit Plan
                      </button>
                    </div>
                  </div>
                ))}
              </div>
            </div>
          )}

          {/* TAB: PAYMENT LEDGER */}
          {activeTab === 'payments' && (
            <div className="space-y-6">
              <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3">
                <div className="min-w-0">
                  <h2 className="text-2xl font-black text-darkForest leading-tight">Payment Transactions Ledger</h2>
                  <p className="text-sm text-mutedText">Server-authoritative financial records & PhonePe verification</p>
                </div>

                <div className="flex flex-col sm:flex-row gap-2 w-full sm:w-auto">
                  <select
                    value={paymentStatusFilter}
                    onChange={(e) => {
                      setPaymentStatusFilter(e.target.value);
                      setPaymentPage(1);
                    }}
                    className="w-full sm:w-auto px-3 py-2 bg-white border border-sageBorder rounded-xl text-sm font-semibold"
                  >
                    <option value="">All Statuses</option>
                    <option value="SUCCESS">SUCCESS</option>
                    <option value="PENDING">PENDING</option>
                    <option value="FAILED">FAILED</option>
                  </select>

                  <select
                    value={showArchivedPayments ? 'archived' : 'current'}
                    onChange={(e) => {
                      setShowArchivedPayments(e.target.value === 'archived');
                      setPaymentPage(1);
                    }}
                    className="w-full sm:w-auto px-3 py-2 bg-white border border-sageBorder rounded-xl text-sm font-semibold"
                  >
                    <option value="current">Current Ledger</option>
                    <option value="archived">Archived</option>
                  </select>
                </div>
              </div>

              <form onSubmit={handlePaymentSearch} className="bg-white rounded-2xl border border-sageBorder shadow-sm p-3 sm:p-4">
                <div className="flex flex-col sm:flex-row gap-2">
                  <input
                    type="text"
                    value={paymentSearchInput}
                    onChange={(e) => setPaymentSearchInput(e.target.value)}
                    placeholder="Search short/full Order ID, user, plan/duration, amount, UTR/ref, membership..."
                    className="flex-1 min-w-0 px-3.5 py-2.5 bg-lightSage border border-sageBorder rounded-xl text-sm text-primaryText focus:outline-none focus:ring-2 focus:ring-forest"
                  />
                  <button
                    type="submit"
                    className="px-4 py-2.5 bg-darkForest hover:bg-forest text-white text-sm font-bold rounded-xl"
                  >
                    Search
                  </button>
                  {(paymentSearch || paymentSearchInput) && (
                    <button
                      type="button"
                      onClick={clearPaymentSearch}
                      className="px-4 py-2.5 bg-white border border-sageBorder text-darkForest text-sm font-bold rounded-xl"
                    >
                      Clear
                    </button>
                  )}
                </div>
                <div className="mt-2 text-[11px] text-mutedText">
                  Search is separate from the Status filter and works in both Current Ledger and Archived.
                </div>
              </form>

              {/* Mobile payment cards keep every ledger field and action visible without horizontal clipping. */}
              <div className="md:hidden space-y-3">
                {paymentsData.payments.map((pm) => (
                  <div key={pm.id} className="bg-white rounded-2xl border border-sageBorder shadow-sm p-4 space-y-3">
                    <div className="flex items-start justify-between gap-3">
                      <div className="min-w-0">
                        <div className="text-[10px] uppercase font-bold text-mutedText">Order ID</div>
                        <div
                          className="font-mono text-xs font-bold text-darkForest"
                          title={pm.orderId}
                        >
                          {pm.displayOrderId || formatDisplayOrderId(pm.orderId)}
                        </div>
                        <div className="text-[10px] text-mutedText mt-0.5">{formatAdminDateTime(pm.createdAt)}</div>
                      </div>
                      <StatusBadge status={pm.status} />
                    </div>

                    <div className="grid grid-cols-2 gap-2 text-xs">
                      <div className="bg-lightSage rounded-xl p-2.5 col-span-2">
                        <div className="text-[10px] uppercase font-bold text-mutedText">User</div>
                        <div className="font-bold text-darkForest">{displayDriverName(pm.user)}</div>
                        <div className="text-[11px] text-mutedText break-all">{displayDriverEmail(pm.user)}</div>
                      </div>

                      <div className="bg-lightSage rounded-xl p-2.5">
                        <div className="text-[10px] uppercase font-bold text-mutedText">Plan / Duration</div>
                        <div className="font-semibold text-darkForest break-words">{pm.planName || '—'}</div>
                      </div>

                      <div className="bg-lightSage rounded-xl p-2.5">
                        <div className="text-[10px] uppercase font-bold text-mutedText">Amount</div>
                        <div className="font-black text-emerald-800">₹{pm.amountRupees}</div>
                      </div>

                      <div className="bg-lightSage rounded-xl p-2.5 col-span-2">
                        <div className="text-[10px] uppercase font-bold text-mutedText">UTR / Ref</div>
                        <div className="font-mono text-xs font-semibold text-indigo-900 break-all">
                          {pm.utr || 'None'}
                        </div>
                      </div>

                      <div className="bg-lightSage rounded-xl p-2.5 col-span-2">
                        <div className="text-[10px] uppercase font-bold text-mutedText">Membership</div>
                        {pm.isMembershipApplied ? (
                          <span className="text-emerald-700 font-bold">✓ Applied</span>
                        ) : (
                          <span className="text-stone-500 font-medium">Not Applied</span>
                        )}
                        {pm.rejectionReason && (
                          <div className="text-[11px] text-red-600 mt-1 break-words">{pm.rejectionReason}</div>
                        )}
                        {pm.isArchived && (
                          <div className="text-[11px] text-stone-600 mt-1 break-words">
                            Archived{pm.archiveReason ? `: ${pm.archiveReason}` : ''}
                          </div>
                        )}
                      </div>
                    </div>

                    <div className="flex flex-wrap gap-2 pt-1">
                      {renderPaymentActions(pm, true)}
                    </div>
                  </div>
                ))}
              </div>

              {/* Desktop ledger keeps the full table layout. */}
              <div className="hidden md:block bg-white rounded-2xl border border-sageBorder overflow-x-auto shadow-sm">
                <table className="min-w-[1180px] w-full text-left text-sm">
                  <thead className="bg-lightSage text-darkForest text-xs font-bold uppercase tracking-wider border-b border-sageBorder">
                    <tr>
                      <th className="px-5 py-3.5">Order ID</th>
                      <th className="px-5 py-3.5">User</th>
                      <th className="px-5 py-3.5">Plan / Duration</th>
                      <th className="px-5 py-3.5">Amount</th>
                      <th className="px-5 py-3.5">UTR / Ref</th>
                      <th className="px-5 py-3.5">Status</th>
                      <th className="px-5 py-3.5">Membership</th>
                      <th className="px-5 py-3.5 text-right">Actions</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-sageBorder">
                    {paymentsData.payments.map((pm) => (
                      <tr key={pm.id} className="hover:bg-warmIvory/60 transition">
                        <td className="px-5 py-3.5 font-mono text-xs font-bold text-darkForest">
                          <div title={pm.orderId}>{pm.displayOrderId || formatDisplayOrderId(pm.orderId)}</div>
                          <div className="text-[10px] text-mutedText font-normal">{formatAdminDateTime(pm.createdAt)}</div>
                        </td>
                        <td className="px-5 py-3.5">
                          <div className="font-semibold text-primaryText">{displayDriverName(pm.user)}</div>
                          <div className="text-xs text-mutedText">{displayDriverEmail(pm.user)}</div>
                        </td>
                        <td className="px-5 py-3.5 font-medium">
                          {pm.planName}
                        </td>
                        <td className="px-5 py-3.5 font-black text-emerald-800">
                          ₹{pm.amountRupees}
                        </td>
                        <td className="px-5 py-3.5 font-mono text-xs font-semibold text-indigo-900">
                          {pm.utr ? (
                            <span className="bg-indigo-50 px-2 py-1 rounded border border-indigo-200">{pm.utr}</span>
                          ) : (
                            <span className="text-stone-400 italic">None</span>
                          )}
                        </td>
                        <td className="px-5 py-3.5">
                          <StatusBadge status={pm.status} />
                          {pm.rejectionReason && (
                            <div className="text-[10px] text-red-600 mt-1 max-w-[150px] truncate" title={pm.rejectionReason}>
                              {pm.rejectionReason}
                            </div>
                          )}
                          {pm.isArchived && (
                            <div className="text-[10px] text-stone-600 mt-1 max-w-[180px] truncate" title={pm.archiveReason || 'Archived by Admin'}>
                              Archived{pm.archiveReason ? `: ${pm.archiveReason}` : ''}
                            </div>
                          )}
                        </td>
                        <td className="px-5 py-3.5 text-xs">
                          {pm.isMembershipApplied ? (
                            <span className="text-emerald-700 font-bold">✓ Applied</span>
                          ) : (
                            <span className="text-stone-400 font-medium">Not Applied</span>
                          )}
                        </td>
                        <td className="px-5 py-3.5 text-right">
                          {renderPaymentActions(pm, false)}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>

              {/* Server-backed pagination: the ledger keeps all transactions in the database and loads 25 at a time. */}
              <div className="bg-white rounded-2xl border border-sageBorder shadow-sm p-4 flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3">
                <div className="text-xs sm:text-sm text-mutedText font-medium">
                  Showing {paymentsData.total === 0 ? 0 : (((paymentsData.page || paymentPage) - 1) * (paymentsData.limit || 25)) + 1}
                  {'–'}
                  {Math.min((paymentsData.page || paymentPage) * (paymentsData.limit || 25), paymentsData.total || 0)}
                  {' of '}
                  {paymentsData.total || 0} transactions
                </div>

                <div className="flex items-center gap-2">
                  <button
                    type="button"
                    onClick={() => setPaymentPage((p) => Math.max(1, p - 1))}
                    disabled={paymentPage <= 1}
                    className="px-3 py-2 rounded-xl border border-sageBorder bg-lightSage text-darkForest text-xs sm:text-sm font-bold disabled:opacity-40 disabled:cursor-not-allowed"
                  >
                    Previous
                  </button>

                  <span className="px-2 text-xs sm:text-sm font-bold text-darkForest whitespace-nowrap">
                    Page {paymentsData.page || paymentPage} of {Math.max(1, paymentsData.totalPages || 1)}
                  </span>

                  <button
                    type="button"
                    onClick={() => setPaymentPage((p) => Math.min(Math.max(1, paymentsData.totalPages || 1), p + 1))}
                    disabled={paymentPage >= Math.max(1, paymentsData.totalPages || 1)}
                    className="px-3 py-2 rounded-xl border border-sageBorder bg-lightSage text-darkForest text-xs sm:text-sm font-bold disabled:opacity-40 disabled:cursor-not-allowed"
                  >
                    Next
                  </button>
                </div>
              </div>
            </div>
          )}

          {/* TAB: APP CONFIGURATION */}
          {activeTab === 'config' && appConfig && (
            <div className="max-w-3xl space-y-6">
              <div>
                <h2 className="text-2xl font-black text-darkForest">Remote App Configuration</h2>
                <p className="text-sm text-mutedText">Changes take effect dynamically on Android without publishing a new APK</p>
              </div>

              <form onSubmit={handleSaveAppConfig} className="bg-white rounded-2xl border border-sageBorder p-6 space-y-5 shadow-sm">
                <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
                  <div>
                    <label className="block text-xs font-bold uppercase text-mutedText mb-1">Telegram Support Handle</label>
                    <input
                      type="text"
                      value={appConfig.telegramHandle || ''}
                      onChange={(e) => setAppConfig({ ...appConfig, telegramHandle: e.target.value })}
                      className="w-full px-4 py-2 bg-lightSage border border-sageBorder rounded-xl text-sm font-semibold"
                    />
                  </div>

                  <div>
                    <label className="block text-xs font-bold uppercase text-mutedText mb-1">UPI ID / Payment Display Ref</label>
                    <input
                      type="text"
                      value={appConfig.upiId || appConfig.merchantDisplayRef || ''}
                      onChange={(e) => setAppConfig({ ...appConfig, upiId: e.target.value, merchantDisplayRef: e.target.value })}
                      placeholder="BHARATPE2U0J0T1J8G45363@unitype"
                      className="w-full px-4 py-2 bg-lightSage border border-sageBorder rounded-xl text-sm font-semibold"
                    />
                  </div>
                </div>

                <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
                  <div>
                    <label className="block text-xs font-bold uppercase text-mutedText mb-1">Payment Mode</label>
                    <select
                      value={appConfig.paymentMode || 'UPI_MANUAL'}
                      onChange={(e) => setAppConfig({ ...appConfig, paymentMode: e.target.value })}
                      className="w-full px-4 py-2 bg-lightSage border border-sageBorder rounded-xl text-sm font-semibold"
                    >
                      <option value="UPI_MANUAL">Direct UPI Payment + Admin Verification (Current)</option>
                      <option value="PHONEPE">PhonePe Payment Gateway</option>
                    </select>
                  </div>

                  <div>
                    <label className="block text-xs font-bold uppercase text-mutedText mb-1">Support Email</label>
                    <input
                      type="email"
                      value={appConfig.supportEmail || ''}
                      onChange={(e) => setAppConfig({ ...appConfig, supportEmail: e.target.value })}
                      className="w-full px-4 py-2 bg-lightSage border border-sageBorder rounded-xl text-sm font-semibold"
                    />
                  </div>
                </div>

                <div>
                  <label className="block text-xs font-bold uppercase text-mutedText mb-1">Payment Instructions (Shown on Android Checkout)</label>
                  <textarea
                    rows="2"
                    value={appConfig.paymentInstructions || ''}
                    onChange={(e) => setAppConfig({ ...appConfig, paymentInstructions: e.target.value })}
                    placeholder="Pay to BHARATPE2U0J0T1J8G45363@unitype and submit UTR number..."
                    className="w-full px-4 py-2 bg-lightSage border border-sageBorder rounded-xl text-sm"
                  />
                </div>

                <div className="pt-4 border-t border-sageBorder space-y-4">
                  <h3 className="text-sm font-bold text-darkForest uppercase">Ride Boss Engine Control</h3>

                  <div className="flex items-center justify-between p-4 bg-lightSage rounded-xl border border-sageBorder">
                    <div>
                      <span className="block text-sm font-bold text-primaryText">Ride Boss Engine</span>
                      <span className="text-xs text-mutedText">
                        Master switch to remotely enable or disable the Ride Boss automation engine across all mobile clients.
                      </span>
                    </div>
                    <div className="flex items-center space-x-3">
                      <span className={`text-xs font-black uppercase px-2.5 py-1 rounded-full ${appConfig.engineEnabled !== false ? 'bg-forest/20 text-forest' : 'bg-red-100 text-red-600'}`}>
                        Ride Boss Engine: {appConfig.engineEnabled !== false ? 'ON' : 'OFF'}
                      </span>
                      <input
                        type="checkbox"
                        id="engineToggle"
                        checked={appConfig.engineEnabled !== false}
                        onChange={(e) => handleToggleEngine(e.target.checked)}
                        className="w-5 h-5 accent-forest rounded cursor-pointer"
                      />
                    </div>
                  </div>
                </div>

                <div className="pt-4 border-t border-sageBorder space-y-4">
                  <h3 className="text-sm font-bold text-darkForest uppercase">Maintenance & Force Update</h3>

                  <div className="flex items-center space-x-3">
                    <input
                      type="checkbox"
                      id="maintToggle"
                      checked={appConfig.maintenance?.isMaintenanceMode || appConfig.maintenanceMode || false}
                      onChange={(e) => setAppConfig({ ...appConfig, maintenanceMode: e.target.checked })}
                      className="w-5 h-5 accent-forest rounded"
                    />
                    <label htmlFor="maintToggle" className="text-sm font-bold text-primaryText">
                      Enable Maintenance Mode (Android app will display maintenance notice)
                    </label>
                  </div>

                  <div>
                    <label className="block text-xs font-bold uppercase text-mutedText mb-1">Maintenance Notice Message</label>
                    <textarea
                      rows="2"
                      value={appConfig.maintenanceMessage || appConfig.maintenance?.message || ''}
                      onChange={(e) => setAppConfig({ ...appConfig, maintenanceMessage: e.target.value })}
                      className="w-full px-4 py-2 bg-lightSage border border-sageBorder rounded-xl text-sm"
                    />
                  </div>
                </div>

                <div className="pt-4 border-t border-sageBorder flex justify-end">
                  <button
                    type="submit"
                    className="px-6 py-2.5 bg-darkForest hover:bg-forest text-warmIvory font-bold rounded-xl shadow transition"
                  >
                    Save Configuration
                  </button>
                </div>
              </form>

              <section className="bg-white rounded-2xl border border-sageBorder p-6 space-y-5 shadow-sm">
                <div>
                  <h3 className="text-sm font-bold text-darkForest uppercase tracking-wider">Manual Telegram APK Update</h3>
                  <p className="text-sm text-mutedText mt-1">Upload your signed APK manually to the official Telegram channel first. Then publish its exact version details here to show the optional update notice in older Ride Boss apps.</p>
                </div>

                <div className="rounded-xl border border-sageBorder bg-lightSage p-4 space-y-1 text-sm">
                  <div className="font-bold text-darkForest">Official APK channel</div>
                  <a href="https://t.me/RideBossOfficial" target="_blank" rel="noreferrer" className="font-semibold text-forest underline">https://t.me/RideBossOfficial</a>
                  {currentAppRelease ? (
                    <div className="pt-2 text-primaryText">Current published release: <strong>v{currentAppRelease.versionName}</strong> (version code {currentAppRelease.versionCode})</div>
                  ) : (
                    <div className="pt-2 text-mutedText">No APK release has been marked as current yet.</div>
                  )}
                </div>

                {admin?.role === 'SUPER_ADMIN' ? (
                  <form onSubmit={handlePublishAppVersion} className="space-y-4">
                    <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
                      <div>
                        <label className="block text-xs font-bold uppercase text-mutedText mb-1">APK Version Code</label>
                        <input
                          type="number"
                          min="1"
                          step="1"
                          required
                          value={releaseForm.versionCode}
                          onChange={(e) => setReleaseForm((prev) => ({ ...prev, versionCode: e.target.value }))}
                          placeholder="Exact versionCode from the signed APK"
                          className="w-full px-4 py-2 bg-lightSage border border-sageBorder rounded-xl text-sm font-semibold"
                        />
                      </div>
                      <div>
                        <label className="block text-xs font-bold uppercase text-mutedText mb-1">APK Version Name</label>
                        <input
                          type="text"
                          maxLength="48"
                          required
                          value={releaseForm.versionName}
                          onChange={(e) => setReleaseForm((prev) => ({ ...prev, versionName: e.target.value }))}
                          placeholder="For example, 2026.11.23"
                          className="w-full px-4 py-2 bg-lightSage border border-sageBorder rounded-xl text-sm font-semibold"
                        />
                      </div>
                    </div>
                    <div>
                      <label className="block text-xs font-bold uppercase text-mutedText mb-1">Release Notes (Optional)</label>
                      <textarea
                        rows="2"
                        maxLength="1000"
                        value={releaseForm.releaseNotes}
                        onChange={(e) => setReleaseForm((prev) => ({ ...prev, releaseNotes: e.target.value }))}
                        placeholder="Briefly describe what's new in this APK."
                        className="w-full px-4 py-2 bg-lightSage border border-sageBorder rounded-xl text-sm"
                      />
                    </div>
                    <div className="text-xs text-mutedText space-y-1">
                      <p>• Upload the signed APK to @RideBossOfficial before publishing this notice.</p>
                      <p>• Enter the APK's exact versionCode and versionName. The version code must be higher than the current published release and cannot be reused.</p>
                      <p>• This only updates release metadata. It does not upload an APK, change minimum supported version, force an update, or block existing customers.</p>
                    </div>
                    <div className="flex justify-end">
                      <button
                        type="submit"
                        disabled={releasePublishing}
                        className="px-6 py-2.5 bg-darkForest hover:bg-forest text-warmIvory font-bold rounded-xl shadow transition disabled:opacity-50"
                      >
                        {releasePublishing ? 'Publishing...' : 'Publish Telegram Update Notice'}
                      </button>
                    </div>
                  </form>
                ) : (
                  <p className="text-sm text-mutedText">Only the Super Admin can publish a new APK update notice.</p>
                )}

                <div className="pt-4 border-t border-sageBorder space-y-3">
                  <h4 className="text-xs font-bold uppercase tracking-wider text-darkForest">Recent Release History</h4>
                  {appVersions.length ? appVersions.slice(0, 5).map((release) => (
                    <div key={release.versionCode} className="flex flex-col sm:flex-row sm:items-center justify-between gap-2 text-sm border-b border-sageBorder/70 pb-2 last:border-0">
                      <div>
                        <span className="font-bold text-darkForest">v{release.versionName}</span>
                        <span className="text-xs text-mutedText ml-2">Code {release.versionCode}</span>
                        {release.releaseDate && <div className="text-xs text-mutedText">{formatAdminDate(release.releaseDate)}</div>}
                      </div>
                      {release.isCurrent ? <StatusBadge status="ACTIVE" /> : <span className="text-xs text-mutedText">Previous release</span>}
                    </div>
                  )) : <p className="text-sm text-mutedText">No release history is available.</p>}
                </div>
              </section>
            </div>
          )}

          {/* TAB: FEATURE FLAGS */}
          {activeTab === 'flags' && (
            <div className="space-y-6">
              <div>
                <h2 className="text-2xl font-black text-darkForest">Feature Flags</h2>
                <p className="text-sm text-mutedText">Remotely enable or disable existing features in the Android app</p>
              </div>

              <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
                {featureFlags.map((flag) => (
                  <div key={flag.id} className="bg-white p-5 rounded-2xl border border-sageBorder shadow-sm flex items-center justify-between">
                    <div>
                      <div className="font-mono text-sm font-bold text-darkForest">{flag.key}</div>
                      <div className="text-xs text-mutedText mt-0.5">{flag.description}</div>
                    </div>
                    <button
                      onClick={() => handleToggleFlag(flag.key, flag.isEnabled)}
                      className={`px-4 py-1.5 rounded-xl font-bold text-xs transition ${
                        flag.isEnabled
                          ? 'bg-emerald-800 text-white'
                          : 'bg-stone-200 text-stone-700'
                      }`}
                    >
                      {flag.isEnabled ? 'ENABLED' : 'DISABLED'}
                    </button>
                  </div>
                ))}
              </div>
            </div>
          )}

          {/* TAB: ANNOUNCEMENTS */}
          {activeTab === 'announcements' && (
            <div className="space-y-6">
              <div className="flex items-center justify-between">
                <div>
                  <h2 className="text-2xl font-black text-darkForest">In-App Announcements</h2>
                  <p className="text-sm text-mutedText">Broadcast news, updates, or alerts to driver welcome screens</p>
                </div>
                <button
                  onClick={() => {
                    const today = new Date().toISOString().split('T')[0];
                    const nextWeek = new Date(Date.now() + 7 * 24 * 60 * 60 * 1000).toISOString().split('T')[0];
                    setActionAnnouncementForm({ title: '', message: '', startDate: today, endDate: nextWeek, isEnabled: true, actionText: '', actionUrl: '' });
                    setActionModal({ type: 'create_announcement' });
                  }}
                  className="px-4 py-2 bg-darkForest hover:bg-forest text-warmIvory font-bold rounded-xl text-sm shadow"
                >
                  + Create Announcement
                </button>
              </div>

              <div className="space-y-4">
                {announcements.map((a) => (
                  <div key={a.id} className="bg-white p-5 rounded-2xl border border-sageBorder shadow-sm flex justify-between items-start">
                    <div>
                      <div className="flex items-center space-x-3">
                        <h3 className="text-lg font-bold text-darkForest">{a.title}</h3>
                        <StatusBadge status={a.isEnabled ? 'ACTIVE' : 'DISABLED'} />
                      </div>
                      <p className="text-sm text-primaryText mt-2">{a.message}</p>
                      <div className="text-xs text-mutedText mt-3 space-x-4">
                        <span>Valid: {formatAdminDate(a.startDate)} – {formatAdminDate(a.endDate)}</span>
                        {a.actionText && <span>Button: <strong>{a.actionText}</strong></span>}
                      </div>
                    </div>

                    <button
                      onClick={async () => {
                        if (confirm('Delete this announcement?')) {
                          await apiCall(`/admin/announcements/${a.id}`, { method: 'DELETE' });
                          loadAnnouncements();
                        }
                      }}
                      className="text-red-600 hover:text-red-800 text-xs font-bold px-3 py-1 bg-red-50 rounded-lg"
                    >
                      Delete
                    </button>
                  </div>
                ))}
              </div>
            </div>
          )}

          {/* TAB: AUDIT LOGS */}
          {activeTab === 'audit' && (
            <div className="space-y-6">
              <div>
                <h2 className="text-2xl font-black text-darkForest">Immutable Audit Logs</h2>
                <p className="text-sm text-mutedText">Permanent record of all operator actions, overrides, and security events</p>
              </div>

              <div className="bg-white rounded-2xl border border-sageBorder overflow-x-auto shadow-sm">
                <table className="min-w-[900px] w-full text-left text-sm">
                  <thead className="bg-lightSage text-darkForest text-xs font-bold uppercase tracking-wider border-b border-sageBorder">
                    <tr>
                      <th className="px-5 py-3.5">Timestamp (IST)</th>
                      <th className="px-5 py-3.5">Admin</th>
                      <th className="px-5 py-3.5">Action</th>
                      <th className="px-5 py-3.5">Target</th>
                      <th className="px-5 py-3.5">Reason / Details</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-sageBorder">
                    {auditLogs.logs.map((log) => (
                      <tr key={log.id} className="hover:bg-warmIvory/60 transition">
                        <td className="px-5 py-3.5 font-mono text-xs text-mutedText">
                          {formatAdminDateTime(log.timestamp)}
                        </td>
                        <td className="px-5 py-3.5 font-semibold text-darkForest">
                          {log.admin?.email || log.adminId}
                        </td>
                        <td className="px-5 py-3.5">
                          <span className="font-mono text-xs font-bold bg-lightSage px-2 py-0.5 rounded text-darkForest">
                            {log.action}
                          </span>
                        </td>
                        <td className="px-5 py-3.5 text-xs">
                          {log.targetType} ({log.targetId ? log.targetId.substring(0, 8) + '...' : '—'})
                        </td>
                        <td className="px-5 py-3.5 text-xs text-primaryText">
                          {log.reason || '—'}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>

              <div className="bg-white rounded-2xl border border-sageBorder shadow-sm p-4 flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3">
                <div className="text-xs sm:text-sm text-mutedText font-medium">
                  Showing {auditLogs.total === 0 ? 0 : (((auditLogs.page || auditPage) - 1) * (auditLogs.limit || 25)) + 1}
                  {'–'}
                  {Math.min((auditLogs.page || auditPage) * (auditLogs.limit || 25), auditLogs.total || 0)}
                  {' of '}
                  {auditLogs.total || 0} audit entries
                </div>

                <div className="flex items-center gap-2">
                  <button
                    type="button"
                    onClick={() => setAuditPage((p) => Math.max(1, p - 1))}
                    disabled={auditPage <= 1}
                    className="px-3 py-2 rounded-xl border border-sageBorder bg-lightSage text-darkForest text-xs sm:text-sm font-bold disabled:opacity-40 disabled:cursor-not-allowed"
                  >
                    Previous
                  </button>

                  <span className="px-2 text-xs sm:text-sm font-bold text-darkForest whitespace-nowrap">
                    Page {auditLogs.page || auditPage} of {Math.max(1, auditLogs.totalPages || 1)}
                  </span>

                  <button
                    type="button"
                    onClick={() => setAuditPage((p) => Math.min(Math.max(1, auditLogs.totalPages || 1), p + 1))}
                    disabled={auditPage >= Math.max(1, auditLogs.totalPages || 1)}
                    className="px-3 py-2 rounded-xl border border-sageBorder bg-lightSage text-darkForest text-xs sm:text-sm font-bold disabled:opacity-40 disabled:cursor-not-allowed"
                  >
                    Next
                  </button>
                </div>
              </div>
            </div>
          )}
        </main>
      </div>

      {/* USER DETAILS CENTERED MODAL */}
      {selectedUser && (
        <div className="fixed inset-0 bg-black/50 z-50 flex items-center justify-center p-3 sm:p-6 animate-fadeIn">
          <div className="bg-white w-full max-w-3xl max-h-[92vh] rounded-2xl shadow-2xl border border-sageBorder overflow-hidden flex flex-col">
            <div className="p-4 sm:p-6 space-y-6 overflow-y-auto custom-scroll">
              <div className="flex justify-between items-start pb-4 border-b border-sageBorder">
                <div>
                  <h2 className="text-xl font-black text-darkForest">{displayDriverName(selectedUser)}</h2>
                  <p className="text-xs text-mutedText">{displayDriverEmail(selectedUser)}</p>
                </div>
                <button
                  onClick={() => setSelectedUser(null)}
                  className="p-2 bg-lightSage rounded-lg text-darkForest font-bold"
                >
                  ✕
                </button>
              </div>

              {/* Status and Action Buttons */}
              <div className="bg-lightSage p-4 rounded-xl flex flex-col sm:flex-row sm:items-center justify-between gap-3">
                <div>
                  <span className="text-xs font-bold uppercase text-mutedText">Account Status: </span>
                  <StatusBadge status={(selectedUser.accountStatus === 'PENDING_PAYMENT' || selectedUser.accountStatus === 'PAYMENT_PENDING') ? 'PENDING' : selectedUser.accountStatus} />
                  {isAdminDriver(selectedUser) ? (
                    <span className="ml-2">
                      <StatusBadge status="ADMIN" />
                    </span>
                  ) : (selectedUser.isLifetimeFree || selectedUser.membership?.isLifetime || selectedUser.membership?.status === 'LIFETIME_FREE') && (
                    <span className="ml-2">
                      <StatusBadge status="LIFETIME_FREE" />
                    </span>
                  )}
                </div>

                <div className="flex flex-wrap gap-2">
                  {((selectedUser.accountStatus === 'PENDING_PAYMENT' || selectedUser.accountStatus === 'PAYMENT_PENDING') && selectedUser.pendingPayment && selectedUser.pendingPayment.utr) && (
                    <button
                      onClick={() => handleOpenApproveModal(selectedUser)}
                      className="px-3 py-1.5 bg-emerald-700 hover:bg-emerald-800 text-white text-xs font-bold rounded-lg shadow transition flex items-center space-x-1"
                    >
                      <span>Approve Membership</span>
                    </button>
                  )}
                  {((selectedUser.accountStatus === 'PENDING_PAYMENT' || selectedUser.accountStatus === 'PAYMENT_PENDING') && (!selectedUser.pendingPayment || !selectedUser.pendingPayment.utr)) && (
                    <button
                      onClick={() => handleOpenActivatePaidPlanModal(selectedUser)}
                      className="px-3 py-1.5 bg-forest hover:bg-darkForest text-warmIvory text-xs font-bold rounded-lg shadow transition flex items-center space-x-1 border border-sageBorder"
                    >
                      <span>Activate Paid Plan</span>
                    </button>
                  )}
                  {selectedUser.accountStatus === 'ACTIVE' ? (
                    <button
                      onClick={() => setActionModal({ type: 'lock_user', data: selectedUser })}
                      className="px-3 py-1.5 bg-rose-700 hover:bg-rose-800 text-white text-xs font-bold rounded-lg"
                    >
                      Lock Account
                    </button>
                  ) : (
                    <button
                      onClick={() => handleUserStatusUpdate(selectedUser.id, 'ACTIVE', 'Admin reactivated account')}
                      className="px-3 py-1.5 bg-emerald-700 hover:bg-emerald-800 text-white text-xs font-bold rounded-lg"
                    >
                      Reactivate Account
                    </button>
                  )}
                  {!isAdminDriver(selectedUser) && (
                    !(selectedUser.isLifetimeFree || selectedUser.membership?.isLifetime || selectedUser.membership?.status === 'LIFETIME_FREE') ? (
                      <button
                        onClick={() => setActionModal({ type: 'grant_lifetime_free', data: selectedUser })}
                        className="px-3 py-1.5 bg-amber-100 hover:bg-amber-200 text-amber-950 border border-amber-400 text-xs font-bold rounded-lg"
                      >
                        ⭐ Free User
                      </button>
                    ) : (
                      <button
                        onClick={() => setActionModal({ type: 'revoke_lifetime_free', data: selectedUser })}
                        className="px-3 py-1.5 bg-rose-100 hover:bg-rose-200 text-rose-800 border border-rose-300 text-xs font-bold rounded-lg"
                      >
                        Revoke Free User
                      </button>
                    )
                  )}
                  <button
                    onClick={() => setActionModal({ type: 'grant_membership', data: selectedUser })}
                    className="px-3 py-1.5 bg-darkForest hover:bg-forest text-white text-xs font-bold rounded-lg"
                  >
                    + Grant Days
                  </button>
                </div>
              </div>

              {/* Driver Profile Information */}
              <div className="bg-white p-4 rounded-xl border border-sageBorder space-y-3">
                <h3 className="text-sm font-bold text-darkForest uppercase tracking-wider">Driver Profile Information</h3>
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-3 text-xs">
                  <div>
                    <span className="text-mutedText block">Driver Name:</span>
                    <span className="font-bold text-darkForest text-sm">{displayDriverName(selectedUser)}</span>
                  </div>
                  <div>
                    <span className="text-mutedText block">Google Email (Login):</span>
                    <span className="font-semibold text-primaryText">{displayDriverEmail(selectedUser)}</span>
                  </div>
                  <div>
                    <span className="text-mutedText block">Mobile Number (Contact):</span>
                    <span className="font-bold text-darkForest">{selectedUser.mobileNumber || '—'}</span>
                  </div>
                  <div>
                    <span className="text-mutedText block">Vehicle Type:</span>
                    <span className="font-bold text-emerald-800">
                      {selectedUser.vehicleType === 'AUTO' || selectedUser.vehicleType === 'AUTO_RICKSHAW' ? '🛺 Auto Rickshaw' : (selectedUser.vehicleType === 'BIKE' ? '🏍️ Bike' : '🚗 Car')}
                    </span>
                  </div>
                  <div className="sm:col-span-2">
                    <span className="text-mutedText block">State / Region:</span>
                    <span className="font-semibold text-primaryText">{selectedUser.state || '—'}</span>
                  </div>
                </div>
              </div>

              {/* Current Membership */}
              <div className="bg-white p-4 rounded-xl border border-sageBorder space-y-3">
                <div className="flex items-center justify-between gap-3">
                  <h3 className="text-sm font-bold text-darkForest uppercase tracking-wider">Current Membership</h3>
                  {selectedUser.currentMembership && (
                    <StatusBadge status={selectedUser.currentMembership.state} />
                  )}
                </div>
                {selectedUser.currentMembership ? (
                  <div className="grid grid-cols-1 sm:grid-cols-3 gap-3 text-xs">
                    <div>
                      <span className="text-mutedText block">Plan:</span>
                      <span className="font-black text-darkForest text-sm">{selectedUser.currentMembership.planName || 'Membership'}</span>
                    </div>
                    <div>
                      <span className="text-mutedText block">State:</span>
                      <span className={`font-black ${selectedUser.currentMembership.state === 'ACTIVE' ? 'text-emerald-800' : 'text-stone-600'}`}>
                        {selectedUser.currentMembership.state}
                      </span>
                    </div>
                    <div>
                      <span className="text-mutedText block">Started:</span>
                      <span className="font-semibold text-primaryText">
                        {selectedUser.currentMembership.startDate ? formatAdminDateTime(selectedUser.currentMembership.startDate) : '—'}
                      </span>
                    </div>
                    <div>
                      <span className="text-mutedText block">
                        {selectedUser.currentMembership.state === 'EXPIRED' ? 'Expired:' : 'Expires:'}
                      </span>
                      <span className="font-semibold text-primaryText">
                        {selectedUser.currentMembership.isLifetime
                          ? 'No Expiry'
                          : selectedUser.currentMembership.expiryDate
                          ? formatAdminDateTime(selectedUser.currentMembership.expiryDate)
                          : '—'}
                      </span>
                    </div>
                    {selectedUser.currentMembership.state === 'ACTIVE' && (
                      <div>
                        <span className="text-mutedText block">Remaining:</span>
                        <span className="font-semibold text-primaryText">
                          {selectedUser.currentMembership.isLifetime
                            ? 'No Expiry'
                            : formatRemainingMembership(selectedUser.currentMembership.remainingSeconds)}
                        </span>
                      </div>
                    )}
                    <div>
                      <span className="text-mutedText block">Access Type:</span>
                      <span className="font-bold text-darkForest">{selectedUser.currentMembership.accessType || 'MEMBERSHIP'}</span>
                    </div>
                    <div>
                      <span className="text-mutedText block">Source:</span>
                      <span className="font-mono font-bold text-darkForest">{selectedUser.currentMembership.source || '—'}</span>
                    </div>
                  </div>
                ) : (
                  <div className="text-xs text-mutedText">No membership record is currently available.</div>
                )}
              </div>

              {/* Free Trial State */}
              <div className="bg-white p-4 rounded-xl border border-sageBorder space-y-2">
                <h3 className="text-sm font-bold text-darkForest uppercase tracking-wider">Free Trial</h3>
                {selectedUser.freeTrial?.claimed ? (
                  <div className="grid grid-cols-1 sm:grid-cols-3 gap-3 text-xs">
                    <div>
                      <span className="text-mutedText block">State:</span>
                      <span className={`font-black ${selectedUser.freeTrial.active ? 'text-emerald-800' : 'text-stone-600'}`}>
                        {selectedUser.freeTrial.active ? 'FREE TRIAL ACTIVE' : 'FREE TRIAL USED'}
                      </span>
                    </div>
                    <div>
                      <span className="text-mutedText block">Started:</span>
                      <span className="font-semibold text-primaryText">
                        {selectedUser.freeTrial.startedAt ? formatAdminDateTime(selectedUser.freeTrial.startedAt) : '—'}
                      </span>
                    </div>
                    <div>
                      <span className="text-mutedText block">Expires:</span>
                      <span className="font-semibold text-primaryText">
                        {selectedUser.freeTrial.expiresAt ? formatAdminDateTime(selectedUser.freeTrial.expiresAt) : '—'}
                      </span>
                    </div>
                  </div>
                ) : (
                  <div className="text-xs text-mutedText">Free trial has not been used.</div>
                )}
              </div>

              {/* Registered Devices */}
              <div>
                <div className="flex justify-between items-center mb-2">
                  <h3 className="text-sm font-bold text-darkForest uppercase">Registered Devices</h3>
                  <button
                    onClick={() => setActionModal({ type: 'reset_device', data: selectedUser })}
                    className="text-xs font-bold text-red-700 hover:text-red-900 bg-red-50 px-2.5 py-1 rounded-lg border border-red-200"
                  >
                    Reset Device Bindings
                  </button>
                </div>

                <div className="space-y-2">
                  {selectedUser.devices?.map((d) => (
                    <div key={d.id} className="p-3 bg-warmIvory rounded-xl border border-sageBorder flex justify-between items-center text-xs">
                      <div>
                        <div className="font-bold text-darkForest">{d.model || 'Android Device'} ({d.androidVersion})</div>
                        <div className="font-mono text-stone-500 text-[10px]">UUID: {d.installationUuid}</div>
                      </div>
                      <StatusBadge status={d.status} />
                    </div>
                  ))}
                </div>
              </div>

              {/* Membership Grants Ledger */}
              <div>
                <h3 className="text-sm font-bold text-darkForest uppercase mb-2">Membership Grants Ledger</h3>
                <div className="space-y-2">
                  {selectedUser.membershipGrants?.map((g) => (
                    <div key={g.id} className="p-3 bg-warmIvory rounded-xl border border-sageBorder text-xs space-y-1">
                      <div className="flex justify-between items-center">
                        <span className="font-bold text-darkForest">+{g.durationDaysSnapshot} Days ({g.planNameSnapshot})</span>
                        <StatusBadge status={g.source} />
                      </div>
                      <div className="text-mutedText">{g.reason || 'Payment activation'}</div>
                      <div className="text-[10px] text-stone-400">Granted: {formatAdminDateTime(g.createdAt)}</div>
                    </div>
                  ))}
                </div>
              </div>
            </div>

            <div className="p-4 sm:px-6 border-t border-sageBorder bg-white shrink-0">
              <button
                onClick={() => setSelectedUser(null)}
                className="w-full py-2.5 bg-darkForest text-warmIvory font-bold rounded-xl"
              >
                Close
              </button>
            </div>
          </div>
        </div>
      )}

      {/* ACTION MODAL (Lock, Grant, Device Reset) */}
      {actionModal && (
        <div className="fixed inset-0 bg-black/60 z-50 flex items-center justify-center p-4">
          <div className="bg-white rounded-2xl max-w-md w-full max-h-[92vh] overflow-y-auto custom-scroll p-4 sm:p-6 space-y-4 shadow-2xl border border-sageBorder">
            <h3 className="text-lg font-black text-darkForest">
              {actionModal.type === 'approve_membership' && 'Approve Membership Payment'}
              {actionModal.type === 'activate_paid_plan' && 'Activate Paid Plan (Payment Recovery)'}
              {actionModal.type === 'lock_user' && 'Lock User Account'}
              {actionModal.type === 'grant_membership' && 'Administrative Membership Extension'}
              {actionModal.type === 'grant_lifetime_free' && '⭐ Grant Free User Status'}
              {actionModal.type === 'revoke_lifetime_free' && 'Revoke Free User Status'}
              {actionModal.type === 'reset_device' && 'Admin Device Reset'}
              {actionModal.type === 'create_plan' && 'Add New Plan'}
              {actionModal.type === 'edit_plan' && 'Edit Plan'}
              {actionModal.type === 'create_announcement' && 'Create Announcement'}
            </h3>

            {actionModal.type === 'approve_membership' && (
              <div className="space-y-3.5 text-xs">
                <div className="bg-emerald-50 border border-emerald-300 rounded-xl p-3 text-xs space-y-1">
                  <div className="font-bold text-emerald-950 flex items-center space-x-1.5">
                    <span>✓</span>
                    <span>Confirm UPI Payment Verification</span>
                  </div>
                  <p className="text-emerald-900 leading-relaxed text-[11px]">
                    Approving will activate the exact purchased membership plan, calculate authoritative expiry date, and activate the driver account.
                  </p>
                </div>

                <div className="bg-lightSage rounded-xl p-3.5 border border-sageBorder space-y-2">
                  <div className="flex justify-between items-center py-1 border-b border-sageBorder/50">
                    <span className="text-mutedText font-semibold">Driver Name / Email:</span>
                    <div className="text-right">
                      <div className="font-bold text-darkForest text-xs">{displayDriverName(actionModal.data)}</div>
                      <div className="text-[10px] text-mutedText font-mono">{displayDriverEmail(actionModal.data)}</div>
                    </div>
                  </div>

                  <div className="flex justify-between items-center py-1 border-b border-sageBorder/50">
                    <span className="text-mutedText font-semibold">Selected Plan:</span>
                    <span className="font-bold text-darkForest bg-white px-2 py-0.5 rounded border border-sageBorder">
                      {actionModal.data.pendingPayment?.planName || '—'} ({actionModal.data.pendingPayment?.durationDays || '—'} Days)
                    </span>
                  </div>

                  <div className="flex justify-between items-center py-1 border-b border-sageBorder/50">
                    <span className="text-mutedText font-semibold">Amount:</span>
                    <span className="font-black text-emerald-800 text-sm">
                      ₹{actionModal.data.pendingPayment?.amountRupees ?? (actionModal.data.pendingPayment?.amountPaise ? actionModal.data.pendingPayment.amountPaise / 100 : '—')}
                    </span>
                  </div>

                  <div className="flex justify-between items-center py-1 border-b border-sageBorder/50">
                    <span className="text-mutedText font-semibold">Order ID:</span>
                    <span
                      className="font-mono font-bold text-darkForest bg-white px-2 py-0.5 rounded border border-sageBorder"
                      title={actionModal.data.pendingPayment?.orderId || ''}
                    >
                      {actionModal.data.pendingPayment?.displayOrderId ||
                        formatDisplayOrderId(actionModal.data.pendingPayment?.orderId)}
                    </span>
                  </div>

                  <div className="flex justify-between items-center py-1 border-b border-sageBorder/50">
                    <span className="text-mutedText font-semibold">UTR / Transaction ID:</span>
                    <span className="font-mono font-bold text-indigo-900 bg-indigo-50 px-2 py-0.5 rounded border border-indigo-200">
                      {actionModal.data.pendingPayment?.utr || '—'}
                    </span>
                  </div>

                  <div className="flex justify-between items-center py-1">
                    <span className="text-mutedText font-semibold">Submitted Date / Time:</span>
                    <span className="text-stone-700 font-medium text-[11px]">
                      {actionModal.data.pendingPayment?.updatedAt
                        ? formatAdminDateTime(actionModal.data.pendingPayment.updatedAt)
                        : actionModal.data.pendingPayment?.createdAt
                        ? formatAdminDateTime(actionModal.data.pendingPayment.createdAt)
                        : '—'}
                    </span>
                  </div>
                </div>
              </div>
            )}

            {actionModal.type === 'activate_paid_plan' && (
              <div className="space-y-3.5 text-xs">
                <div className="bg-forest/10 border border-forest/30 rounded-xl p-3 text-xs space-y-1">
                  <div className="font-bold text-darkForest flex items-center space-x-1.5">
                    <span>⚡</span>
                    <span>Paid Customer Recovery (No Payment Row)</span>
                  </div>
                  <p className="text-stone-700 leading-relaxed text-[11px]">
                    This driver completed payment via UPI, but no backend transaction was recorded. Verify their payment UTR to grant the exact purchased duration without asking them to pay again.
                  </p>
                </div>

                <div className="bg-lightSage rounded-xl p-3.5 border border-sageBorder space-y-2.5">
                  <div className="flex justify-between items-center py-1 border-b border-sageBorder/50">
                    <span className="text-mutedText font-semibold">Driver Name:</span>
                    <span className="font-bold text-darkForest">{displayDriverName(actionModal.data)}</span>
                  </div>
                  <div className="flex justify-between items-center py-1 border-b border-sageBorder/50">
                    <span className="text-mutedText font-semibold">Email:</span>
                    <span className="font-mono text-stone-700 text-[11px]">{displayDriverEmail(actionModal.data)}</span>
                  </div>

                  <div>
                    <label className="block text-xs font-bold text-darkForest mb-1">Select Purchased Plan *</label>
                    <select
                      value={recoveryPlanId}
                      onChange={(e) => setRecoveryPlanId(e.target.value)}
                      disabled={recoveryPlansLoading || recoveryPlans.length === 0}
                      className="w-full px-3 py-2 bg-white border border-sageBorder rounded-xl text-xs font-bold text-darkForest focus:outline-none focus:ring-2 focus:ring-forest disabled:opacity-60"
                    >
                      <option value="" disabled>
                        {recoveryPlansLoading ? 'Loading current plans…' :
                          recoveryPlans.length === 0 ? 'No enabled plans' : 'Select purchased plan'}
                      </option>
                      {recoveryPlans.map((plan) => (
                        <option key={plan.id} value={plan.id}>
                          {window.RideBossAdminRecovery.recoveryPlanLabel(plan)}
                        </option>
                      ))}
                    </select>
                    {recoveryPlansError && (
                      <div className="mt-2 space-y-2 text-red-700">
                        <p>{recoveryPlansError}</p>
                        <button type="button" onClick={loadRecoveryPlans} className="font-bold underline">
                          Retry loading plans
                        </button>
                      </div>
                    )}
                  </div>

                  <div>
                    <label className="block text-xs font-bold text-darkForest mb-1">
                      UTR / Transaction ID * <span className="text-rose-600 font-normal">(Required)</span>
                    </label>
                    <input
                      type="text"
                      required
                      placeholder="e.g. 524109845672 or UPI ref"
                      value={recoveryUtr}
                      onChange={(e) => setRecoveryUtr(e.target.value)}
                      className="w-full px-3 py-2 bg-white border border-sageBorder rounded-xl text-xs font-mono font-bold text-indigo-950 focus:outline-none focus:ring-2 focus:ring-forest"
                    />
                  </div>

                  <div>
                    <label className="block text-xs font-bold text-darkForest mb-1">
                      Admin Note <span className="text-mutedText font-normal">(Optional)</span>
                    </label>
                    <input
                      type="text"
                      placeholder="e.g. Verified on GPay/Bank statement"
                      value={recoveryNote}
                      onChange={(e) => setRecoveryNote(e.target.value)}
                      className="w-full px-3 py-2 bg-white border border-sageBorder rounded-xl text-xs text-darkForest focus:outline-none focus:ring-2 focus:ring-forest"
                    />
                  </div>
                </div>
              </div>
            )}

            {actionModal.type === 'grant_lifetime_free' && (
              <div className="bg-amber-50 border border-amber-300 rounded-xl p-3.5 text-xs space-y-1.5">
                <div className="font-bold text-amber-950">
                  Target Driver: <span className="underline">{displayDriverName(actionModal.data)}</span> ({displayDriverEmail(actionModal.data)})
                </div>
                <p className="text-amber-900 leading-relaxed">
                  ✓ <strong>No payment required</strong><br/>
                  ✓ Membership becomes <strong>ACTIVE immediately</strong><br/>
                  ✓ <strong>No expiry date</strong> (unlocked forever)<br/>
                  ✓ Creates exactly 1 MembershipGrant (<code>ADMIN_LIFETIME_FREE</code>)<br/>
                  ✓ Logs Admin ID, User Gmail, reason/notes & timestamp to Audit Logs
                </p>
              </div>
            )}

            {actionModal.type === 'revoke_lifetime_free' && (
              <div className="bg-rose-50 border border-rose-200 rounded-xl p-3.5 text-xs space-y-1.5">
                <div className="font-bold text-rose-950">
                  Target Driver: <span className="underline">{displayDriverName(actionModal.data)}</span> ({displayDriverEmail(actionModal.data)})
                </div>
                <p className="text-rose-800 leading-relaxed">
                  ⚠️ This action will immediately revoke the user's Free User status and mark their account and membership as <strong>EXPIRED</strong>.
                </p>
              </div>
            )}

            {actionModal.type === 'grant_membership' && (
              <div>
                <label className="block text-xs font-bold uppercase text-mutedText mb-1">Days to Add</label>
                <select
                  value={actionDays}
                  onChange={(e) => setActionDays(parseInt(e.target.value))}
                  className="w-full px-4 py-2 bg-lightSage border border-sageBorder rounded-xl text-sm font-semibold"
                >
                  <option value="1">+1 Day (Support Trial)</option>
                  <option value="3">+3 Days</option>
                  <option value="7">+7 Days</option>
                  <option value="15">+15 Days</option>
                  <option value="30">+30 Days</option>
                </select>
              </div>
            )}

            {(actionModal.type === 'create_plan' || actionModal.type === 'edit_plan') && (
              <div className="space-y-3 text-xs">
                <div>
                  <label className="font-bold text-mutedText">Plan Name</label>
                  <input
                    type="text"
                    value={actionPlanForm.name}
                    onChange={(e) => setActionPlanForm({ ...actionPlanForm, name: e.target.value })}
                    className="w-full px-3 py-2 bg-lightSage rounded-lg mt-1"
                  />
                </div>
                <div>
                  <label className="font-bold text-mutedText">Price (₹)</label>
                  <input
                    type="number"
                    value={actionPlanForm.priceRupees}
                    onChange={(e) => setActionPlanForm({ ...actionPlanForm, priceRupees: parseFloat(e.target.value) })}
                    className="w-full px-3 py-2 bg-lightSage rounded-lg mt-1"
                  />
                </div>
                <div>
                  <label className="font-bold text-mutedText">Duration (Days)</label>
                  <input
                    type="number"
                    value={actionPlanForm.durationDays}
                    onChange={(e) => setActionPlanForm({ ...actionPlanForm, durationDays: parseInt(e.target.value) })}
                    className="w-full px-3 py-2 bg-lightSage rounded-lg mt-1"
                  />
                </div>
                <div>
                  <label htmlFor="membership-plan-display-order" className="font-bold text-mutedText">Display Order</label>
                  <input
                    id="membership-plan-display-order"
                    type="number"
                    min="1"
                    step="1"
                    required
                    value={actionPlanForm.displayOrder}
                    onChange={(e) => setActionPlanForm({
                      ...actionPlanForm,
                      displayOrder: e.target.value === '' ? '' : Number(e.target.value),
                    })}
                    className="w-full px-3 py-2 bg-lightSage rounded-lg mt-1"
                  />
                  <p className="mt-1 text-[11px] text-mutedText">Lower number appears first</p>
                </div>
              </div>
            )}

            {(actionModal.type === 'lock_user' || actionModal.type === 'grant_membership' || actionModal.type === 'grant_lifetime_free' || actionModal.type === 'revoke_lifetime_free' || actionModal.type === 'reset_device') && (
              <div className="bg-lightSage border border-sageBorder rounded-xl p-3 text-xs text-mutedText">
                Audit reason is recorded automatically. No notes are required.
              </div>
            )}

            {actionModal.type === 'create_announcement' && (
              <div className="space-y-3 text-xs">
                <div>
                  <label className="font-bold text-mutedText">Title</label>
                  <input
                    type="text"
                    value={actionAnnouncementForm.title}
                    onChange={(e) => setActionAnnouncementForm({ ...actionAnnouncementForm, title: e.target.value })}
                    className="w-full px-3 py-2 bg-lightSage rounded-lg mt-1"
                  />
                </div>
                <div>
                  <label className="font-bold text-mutedText">Message</label>
                  <textarea
                    rows="2"
                    value={actionAnnouncementForm.message}
                    onChange={(e) => setActionAnnouncementForm({ ...actionAnnouncementForm, message: e.target.value })}
                    className="w-full px-3 py-2 bg-lightSage rounded-lg mt-1"
                  />
                </div>
              </div>
            )}

            <div className="flex justify-end space-x-3 pt-4 border-t border-sageBorder">
              <button
                onClick={() => { setActionModal(null); setActionReason(''); }}
                className="px-4 py-2 bg-stone-100 hover:bg-stone-200 text-stone-700 font-bold rounded-xl text-xs"
              >
                Cancel
              </button>

              {actionModal.type === 'approve_membership' ? (
                <button
                  onClick={() => handleConfirmApproveMembership(actionModal.data)}
                  disabled={loading}
                  className="px-5 py-2 bg-emerald-700 hover:bg-emerald-800 text-white font-bold rounded-xl text-xs shadow transition disabled:opacity-50"
                >
                  Approve Membership
                </button>
              ) : actionModal.type === 'activate_paid_plan' ? (
                <button
                  onClick={() => handleConfirmActivatePaidPlan(actionModal.data)}
                  disabled={loading || recoveryPlansLoading || !recoveryPlanId || !recoveryUtr.trim()}
                  className="px-5 py-2 bg-forest hover:bg-darkForest text-warmIvory font-bold rounded-xl text-xs shadow transition disabled:opacity-50"
                >
                  Activate Paid Plan
                </button>
              ) : (
                <button
                  onClick={async () => {
                    if (actionModal.type === 'lock_user') {
                      await handleUserStatusUpdate(actionModal.data.id, 'LOCKED');
                    } else if (actionModal.type === 'grant_membership') {
                      await handleGrantMembership(actionModal.data.id);
                    } else if (actionModal.type === 'grant_lifetime_free') {
                      await handleGrantLifetimeFree(actionModal.data.id);
                    } else if (actionModal.type === 'revoke_lifetime_free') {
                      await handleRevokeLifetimeFree(actionModal.data.id);
                    } else if (actionModal.type === 'reset_device') {
                      await handleDeviceReset(actionModal.data.id);
                    } else if (actionModal.type === 'create_plan') {
                      await apiCall('/admin/plans', { method: 'POST', body: JSON.stringify(actionPlanForm) });
                      setActionModal(null);
                      loadPlans();
                    } else if (actionModal.type === 'edit_plan') {
                      await apiCall(`/admin/plans/${actionPlanForm.id}`, { method: 'PUT', body: JSON.stringify(actionPlanForm) });
                      setActionModal(null);
                      loadPlans();
                    } else if (actionModal.type === 'create_announcement') {
                      await apiCall('/admin/announcements', { method: 'POST', body: JSON.stringify(actionAnnouncementForm) });
                      setActionModal(null);
                      loadAnnouncements();
                    }
                  }}
                  disabled={(actionModal.type === 'create_plan' || actionModal.type === 'edit_plan') &&
                    (!Number.isSafeInteger(actionPlanForm.displayOrder) || actionPlanForm.displayOrder < 1)}
                  className="px-5 py-2 bg-darkForest hover:bg-forest text-warmIvory font-bold rounded-xl text-xs shadow disabled:opacity-50 disabled:cursor-not-allowed"
                >
                  Confirm
                </button>
              )}
            </div>
          </div>
        </div>
      )}

      {/* PASSWORD CHANGE MODAL */}
      {showPasswordChangeModal && (
        <div className="fixed inset-0 bg-black/60 z-50 flex items-center justify-center p-4">
          <div className="bg-white rounded-2xl max-w-md w-full p-6 space-y-4 shadow-2xl border border-sageBorder">
            <h3 className="text-lg font-black text-darkForest">Update Admin Password</h3>
            <p className="text-xs text-mutedText">Please set a secure permanent password for your admin account.</p>

            <form onSubmit={handleChangePassword} className="space-y-4">
              <div>
                <label className="block text-xs font-bold uppercase text-mutedText mb-1">Current Password</label>
                <input
                  type="password"
                  required
                  value={currPassword}
                  onChange={(e) => setCurrPassword(e.target.value)}
                  className="w-full px-4 py-2 bg-lightSage border border-sageBorder rounded-xl text-sm"
                />
              </div>

              <div>
                <label className="block text-xs font-bold uppercase text-mutedText mb-1">New Password (Min 8 Chars)</label>
                <input
                  type="password"
                  required
                  value={newPassword}
                  onChange={(e) => setNewPassword(e.target.value)}
                  className="w-full px-4 py-2 bg-lightSage border border-sageBorder rounded-xl text-sm"
                />
              </div>

              <div className="flex justify-end space-x-3 pt-3">
                <button
                  type="button"
                  onClick={() => setShowPasswordChangeModal(false)}
                  className="px-4 py-2 bg-stone-100 text-stone-700 font-bold rounded-xl text-xs"
                >
                  Later
                </button>
                <button
                  type="submit"
                  className="px-5 py-2 bg-darkForest hover:bg-forest text-warmIvory font-bold rounded-xl text-xs shadow"
                >
                  Save New Password
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
      {/* IOS ADD TO HOME SCREEN HELPER MODAL */}
      {showIosGuide && (
        <div className="fixed inset-0 bg-black/60 z-50 flex items-center justify-center p-4">
          <div className="bg-white rounded-2xl max-w-sm w-full p-6 space-y-4 shadow-2xl border border-sageBorder text-center">
            <img
              src="/admin-brand-icon.jpg"
              alt="Ride Boss"
              className="w-16 h-16 rounded-2xl object-cover mx-auto shadow border border-sageBorder"
            />
            <h3 className="text-lg font-black text-darkForest">Install on iPhone / iPad</h3>
            <div className="text-left text-xs text-mutedText space-y-2.5 bg-lightSage p-4 rounded-xl border border-sageBorder">
              <p className="flex items-center space-x-2">
                <span className="font-bold text-darkForest">1.</span>
                <span>Tap the <strong>Share</strong> button (box with arrow ↑) in Safari.</span>
              </p>
              <p className="flex items-center space-x-2">
                <span className="font-bold text-darkForest">2.</span>
                <span>Scroll down and tap <strong>"Add to Home Screen"</strong> (➕).</span>
              </p>
              <p className="flex items-center space-x-2">
                <span className="font-bold text-darkForest">3.</span>
                <span>Tap <strong>"Add"</strong> in top right to launch full-screen PWA!</span>
              </p>
            </div>
            <button
              type="button"
              onClick={() => setShowIosGuide(false)}
              className="w-full py-2.5 bg-darkForest hover:bg-forest text-warmIvory font-bold rounded-xl text-xs shadow"
            >
              Got It
            </button>
          </div>
        </div>
      )}
    </div>
  );
}

ReactDOM.createRoot(document.getElementById('root')).render(<App />);
