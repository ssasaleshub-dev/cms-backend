package com.ssa.client.student;

public enum StudentStatus {

	ENQUIRY, APPLIED, OFFERED, ENROLLED, COMPLETED, WITHDRAWN;

	/** Whether the agent has earned a commission for a student at this stage. */
	public boolean earnsCommission() {
		return this == ENROLLED || this == COMPLETED;
	}

}
