package com.tt.models;

public class Player
{
    private String cmsId;
    private String name;
    private String email;
    private int weeklyCredits;
    private int penaltyCount;
    private String userRole;
    private String referredByCmsId;

    public Player(String cmsId, String name, String email, int weeklyCredits, int penaltyCount, String userRole, String referredByCmsId) {
        this.cmsId = cmsId;
        this.name = name;
        this.email = email;
        this.weeklyCredits = weeklyCredits;
        this.penaltyCount = penaltyCount;
        this.userRole = userRole;
        this.referredByCmsId = referredByCmsId;
    }

    public String getCmsId() {
        return cmsId;
    }

    public void setCmsId(String cmsId) {
        this.cmsId = cmsId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public int getWeeklyCredits()
    { return weeklyCredits;}

    public void setWeeklyCredits(int weeklyCredits) {
        this.weeklyCredits = weeklyCredits;
    }

    public int getPenaltyCount() {
        return penaltyCount;
    }

    public void setPenaltyCount(int penaltyCount) {
        this.penaltyCount = penaltyCount;
    }

    public String getUserRole() {
        return userRole;
    }

    public void setUserRole(String userRole) {
        this.userRole = userRole;
    }

    public String getReferredByCmsId() {
        return referredByCmsId;
    }

    public void setReferredByCmsId(String referredByCmsId) {
        this.referredByCmsId = referredByCmsId;
    }

    public boolean isAdmin() {
        return "ADMIN".equalsIgnoreCase(userRole);
    }
}
