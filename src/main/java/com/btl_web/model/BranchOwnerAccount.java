package com.btl_web.model;

public class BranchOwnerAccount {
    private final String branchId;
    private final String branchName;
    private final String ownerUsername;

    public BranchOwnerAccount(String branchId, String branchName, String ownerUsername) {
        this.branchId = branchId;
        this.branchName = branchName;
        this.ownerUsername = ownerUsername;
    }

    public String getBranchId() {
        return branchId;
    }

    public String getBranchName() {
        return branchName;
    }

    public String getOwnerUsername() {
        return ownerUsername;
    }
}
