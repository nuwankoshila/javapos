package com.smartpos.security;

import com.smartpos.models.Models.User;
import com.smartpos.utilities.AppConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Maintains the current login session.
 * Singleton accessed throughout the application.
 */
public final class SessionManager {

    private static final Logger log = LoggerFactory.getLogger(SessionManager.class);
    private static final SessionManager INSTANCE = new SessionManager();

    private User          currentUser;
    private UUID          workstationId;
    private String        terminalId;
    private LocalDateTime sessionStart;
    private String        cashSessionId;

    private SessionManager() {}

    public static SessionManager getInstance() { return INSTANCE; }

    // ── Login / Logout ─────────────────────────────────────────────────────────

    public void login(User user) {
        this.currentUser    = user;
        this.terminalId     = AppConfig.getTerminalId();
        this.sessionStart   = LocalDateTime.now();
        log.info("Session started: {} ({}) at {}", user.getUsername(), user.getRoleName(), terminalId);
    }

    public void logout() {
        if (currentUser != null) {
            log.info("Session ended: {}", currentUser.getUsername());
        }
        currentUser    = null;
        sessionStart   = null;
        cashSessionId  = null;
    }

    public boolean isLoggedIn()         { return currentUser != null; }
    public User    getCurrentUser()     { return currentUser; }
    public String  getTerminalId()      { return terminalId != null ? terminalId : AppConfig.getTerminalId(); }
    public UUID    getWorkstationId()   { return workstationId; }
    public void    setWorkstationId(UUID id) { this.workstationId = id; }
    public String  getCashSessionId()   { return cashSessionId; }
    public void    setCashSessionId(String id) { this.cashSessionId = id; }
    public LocalDateTime getSessionStart() { return sessionStart; }

    // ── Permission Helpers ─────────────────────────────────────────────────────

    public boolean isAdmin() {
        return currentUser != null && currentUser.isAdmin();
    }

    public boolean isManagerOrAbove() {
        return currentUser != null && (currentUser.isAdmin() || currentUser.isManager());
    }

    public boolean isCashier() {
        return currentUser != null && currentUser.isCashier();
    }

    public boolean canManageInventory() { return isManagerOrAbove(); }
    public boolean canViewReports()     { return isManagerOrAbove(); }
    public boolean canManageUsers()     { return isAdmin(); }
    public boolean canDeleteSales()     { return isAdmin(); }
    public boolean canApplyDiscount()   { return true; } // all roles, limit by settings
    public boolean canRefund()          { return isManagerOrAbove(); }
    public boolean canAdjustStock()     { return isManagerOrAbove(); }
    public boolean canManageSync()      { return isAdmin(); }
    public boolean canManageSettings()  { return isAdmin(); }
}
