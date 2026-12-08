package com.bornfire.xbrl.entities;

import java.io.Serializable;
import java.util.Date;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.Id;
import javax.persistence.Table;
import javax.persistence.Temporal;
import javax.persistence.TemporalType;

@Entity
@Table(name = "RT_MC_SPECIAL_ALLOCATIONS")
public class RT_MC_SPECIAL_ALLOCATIONS_ENTITY implements Serializable {
	private static final long serialVersionUID = 1L;

	@Id
	@Column(name = "RULE_ID", length = 150)
	private String ruleId;

	@Column(name = "FORM_MODE", length = 50, nullable = false)
	private String formMode;

	@Column(name = "TARGET_TYPE", length = 20, nullable = false)
	private String targetType;

	@Column(name = "TARGET_KEY", length = 100, nullable = false)
	private String targetKey;

	@Column(name = "ALLOC_MODE", length = 20)
	private String allocMode;

	@Column(name = "POPUP_ENABLED", length = 1)
	private String popupEnabled;

	@Column(name = "POPUP_TYPE", length = 30)
	private String popupType;

	@Column(name = "POPUP_TITLE", length = 150)
	private String popupTitle;

	@Column(name = "POPUP_MESSAGE", length = 500)
	private String popupMessage;

	@Column(name = "ENTRY_USER", length = 50)
	private String entryUser;

	@Temporal(TemporalType.TIMESTAMP)
	@Column(name = "ENTRY_TIME")
	private Date entryTime;

	@Column(name = "MODIFY_USER", length = 50)
	private String modifyUser;

	@Temporal(TemporalType.TIMESTAMP)
	@Column(name = "MODIFY_TIME")
	private Date modifyTime;

	public RT_MC_SPECIAL_ALLOCATIONS_ENTITY() {
		super();
	}

	public String getRuleId() {
		return ruleId;
	}

	public void setRuleId(String ruleId) {
		this.ruleId = ruleId;
	}

	public String getFormMode() {
		return formMode;
	}

	public void setFormMode(String formMode) {
		this.formMode = formMode;
	}

	public String getTargetType() {
		return targetType;
	}

	public void setTargetType(String targetType) {
		this.targetType = targetType;
	}

	public String getTargetKey() {
		return targetKey;
	}

	public void setTargetKey(String targetKey) {
		this.targetKey = targetKey;
	}

	public String getAllocMode() {
		return allocMode;
	}

	public void setAllocMode(String allocMode) {
		this.allocMode = allocMode;
	}

	public String getPopupEnabled() {
		return popupEnabled;
	}

	public void setPopupEnabled(String popupEnabled) {
		this.popupEnabled = popupEnabled;
	}

	public String getPopupType() {
		return popupType;
	}

	public void setPopupType(String popupType) {
		this.popupType = popupType;
	}

	public String getPopupTitle() {
		return popupTitle;
	}

	public void setPopupTitle(String popupTitle) {
		this.popupTitle = popupTitle;
	}

	public String getPopupMessage() {
		return popupMessage;
	}

	public void setPopupMessage(String popupMessage) {
		this.popupMessage = popupMessage;
	}

	public String getEntryUser() {
		return entryUser;
	}

	public void setEntryUser(String entryUser) {
		this.entryUser = entryUser;
	}

	public Date getEntryTime() {
		return entryTime;
	}

	public void setEntryTime(Date entryTime) {
		this.entryTime = entryTime;
	}

	public String getModifyUser() {
		return modifyUser;
	}

	public void setModifyUser(String modifyUser) {
		this.modifyUser = modifyUser;
	}

	public Date getModifyTime() {
		return modifyTime;
	}

	public void setModifyTime(Date modifyTime) {
		this.modifyTime = modifyTime;
	}
}
