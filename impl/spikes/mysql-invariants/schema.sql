-- THROWAWAY SPIKE ONLY. Runs in a disposable MySQL 8 container; never on project DB.
CREATE DATABASE attendance_invariant_spike;
USE attendance_invariant_spike;

CREATE TABLE memberships (
  tenant_id BIGINT NOT NULL,
  id BIGINT NOT NULL,
  PRIMARY KEY (tenant_id, id)
) ENGINE=InnoDB;

CREATE TABLE employee_bank_accounts (
  tenant_id BIGINT NOT NULL,
  id BIGINT NOT NULL,
  membership_id BIGINT NOT NULL,
  status VARCHAR(24) NOT NULL,
  PRIMARY KEY (tenant_id, id),
  UNIQUE KEY uq_bank_owner (tenant_id, membership_id, id),
  CONSTRAINT fk_bank_owner FOREIGN KEY (tenant_id, membership_id)
    REFERENCES memberships (tenant_id, id) ON DELETE RESTRICT
) ENGINE=InnoDB;

CREATE TABLE payroll_lines (
  tenant_id BIGINT NOT NULL,
  id BIGINT NOT NULL,
  revision_id BIGINT NOT NULL,
  net DECIMAL(19,0) NOT NULL,
  currency CHAR(3) NOT NULL,
  membership_id BIGINT NOT NULL,
  bank_ref BIGINT NOT NULL,
  PRIMARY KEY (tenant_id, id),
  UNIQUE KEY uq_line_obligation (tenant_id, id, revision_id, net, currency, membership_id, bank_ref),
  CONSTRAINT fk_line_bank FOREIGN KEY (tenant_id, membership_id, bank_ref)
    REFERENCES employee_bank_accounts (tenant_id, membership_id, id) ON DELETE RESTRICT
) ENGINE=InnoDB;

CREATE TABLE payment_obligations (
  tenant_id BIGINT NOT NULL,
  id BIGINT NOT NULL,
  payroll_line_id BIGINT NOT NULL,
  revision_id BIGINT NOT NULL,
  amount DECIMAL(19,0) NOT NULL,
  currency CHAR(3) NOT NULL,
  membership_id BIGINT NOT NULL,
  bank_ref BIGINT NOT NULL,
  PRIMARY KEY (tenant_id, id),
  UNIQUE KEY uq_obligation_item (tenant_id, id, revision_id, amount, currency, membership_id, bank_ref),
  UNIQUE KEY uq_obligation_line (tenant_id, payroll_line_id),
  CONSTRAINT ck_obligation_positive CHECK (amount > 0),
  CONSTRAINT fk_obligation_line FOREIGN KEY
    (tenant_id, payroll_line_id, revision_id, amount, currency, membership_id, bank_ref)
    REFERENCES payroll_lines
    (tenant_id, id, revision_id, net, currency, membership_id, bank_ref) ON DELETE RESTRICT
) ENGINE=InnoDB;

CREATE TABLE disbursement_orders (
  tenant_id BIGINT NOT NULL,
  id BIGINT NOT NULL,
  revision_id BIGINT NOT NULL,
  currency CHAR(3) NOT NULL,
  created_by_membership_id BIGINT NOT NULL,
  signed_by_membership_id BIGINT NULL,
  status VARCHAR(36) NOT NULL,
  PRIMARY KEY (tenant_id, id),
  UNIQUE KEY uq_order_item (tenant_id, id, revision_id, currency),
  CONSTRAINT ck_order_separate_signer CHECK
    (signed_by_membership_id IS NULL OR signed_by_membership_id <> created_by_membership_id),
  CONSTRAINT fk_order_creator FOREIGN KEY (tenant_id, created_by_membership_id)
    REFERENCES memberships (tenant_id, id) ON DELETE RESTRICT,
  CONSTRAINT fk_order_signer FOREIGN KEY (tenant_id, signed_by_membership_id)
    REFERENCES memberships (tenant_id, id) ON DELETE RESTRICT
) ENGINE=InnoDB;

CREATE TABLE disbursement_items (
  tenant_id BIGINT NOT NULL,
  id BIGINT NOT NULL,
  order_id BIGINT NOT NULL,
  obligation_id BIGINT NOT NULL,
  revision_id BIGINT NOT NULL,
  amount DECIMAL(19,0) NOT NULL,
  currency CHAR(3) NOT NULL,
  membership_id BIGINT NOT NULL,
  obligation_bank_ref BIGINT NOT NULL,
  beneficiary_bank_revision_id BIGINT NOT NULL,
  status VARCHAR(36) NOT NULL,
  replaces_item_id BIGINT NULL,
  approval_subject_id BIGINT NULL,
  hold_key BIGINT GENERATED ALWAYS AS
    (CASE WHEN status IN ('DRAFT','SIGNED','IN_FLIGHT','UNKNOWN_TIMEOUT','SETTLED','RETURN_PENDING_EVIDENCE')
      THEN obligation_id ELSE NULL END) STORED,
  PRIMARY KEY (tenant_id, id),
  UNIQUE KEY uq_item_hold (tenant_id, hold_key),
  UNIQUE KEY uq_item_replacement (tenant_id, id, obligation_id, membership_id),
  CONSTRAINT ck_item_original_bank CHECK
    (replaces_item_id IS NOT NULL OR beneficiary_bank_revision_id = obligation_bank_ref),
  CONSTRAINT ck_item_replacement_approval CHECK
    (replaces_item_id IS NULL OR approval_subject_id IS NOT NULL),
  CONSTRAINT fk_item_order FOREIGN KEY (tenant_id, order_id, revision_id, currency)
    REFERENCES disbursement_orders (tenant_id, id, revision_id, currency) ON DELETE RESTRICT,
  CONSTRAINT fk_item_obligation FOREIGN KEY
    (tenant_id, obligation_id, revision_id, amount, currency, membership_id, obligation_bank_ref)
    REFERENCES payment_obligations
    (tenant_id, id, revision_id, amount, currency, membership_id, bank_ref) ON DELETE RESTRICT,
  CONSTRAINT fk_item_bank FOREIGN KEY (tenant_id, membership_id, beneficiary_bank_revision_id)
    REFERENCES employee_bank_accounts (tenant_id, membership_id, id) ON DELETE RESTRICT,
  CONSTRAINT fk_item_replaces FOREIGN KEY
    (tenant_id, replaces_item_id, obligation_id, membership_id)
    REFERENCES disbursement_items (tenant_id, id, obligation_id, membership_id) ON DELETE RESTRICT
) ENGINE=InnoDB;

CREATE TABLE approval_revisions (
  tenant_id BIGINT NOT NULL,
  id BIGINT NOT NULL,
  sod_profile VARCHAR(24) NOT NULL,
  owner_membership_id BIGINT NOT NULL,
  beneficiary_membership_id BIGINT NULL,
  beneficiary_guard_id BIGINT GENERATED ALWAYS AS
    (COALESCE(beneficiary_membership_id, 0)) STORED,
  PRIMARY KEY (tenant_id, id),
  UNIQUE KEY uq_approval_participant_fk
    (tenant_id, id, sod_profile, owner_membership_id, beneficiary_guard_id),
  CONSTRAINT ck_approval_beneficiary CHECK
    (sod_profile <> 'SELF_EXCLUDED' OR beneficiary_membership_id IS NOT NULL)
) ENGINE=InnoDB;

CREATE TABLE approval_participants (
  tenant_id BIGINT NOT NULL,
  id BIGINT NOT NULL,
  revision_id BIGINT NOT NULL,
  sod_profile VARCHAR(24) NOT NULL,
  owner_membership_id BIGINT NOT NULL,
  beneficiary_guard_id BIGINT NOT NULL,
  membership_id BIGINT NOT NULL,
  duty_group VARCHAR(16) NOT NULL,
  PRIMARY KEY (tenant_id, id),
  UNIQUE KEY uq_participant_member (tenant_id, revision_id, membership_id),
  UNIQUE KEY uq_participant_stage (tenant_id, id, revision_id, sod_profile, duty_group),
  CONSTRAINT ck_participant_owner CHECK
    ((duty_group <> 'REVIEW' OR
       (membership_id <> owner_membership_id AND membership_id <> beneficiary_guard_id))
     AND (duty_group <> 'PEER' OR membership_id <> owner_membership_id)),
  CONSTRAINT fk_participant_revision FOREIGN KEY
    (tenant_id, revision_id, sod_profile, owner_membership_id, beneficiary_guard_id)
    REFERENCES approval_revisions
    (tenant_id, id, sod_profile, owner_membership_id, beneficiary_guard_id) ON DELETE RESTRICT
) ENGINE=InnoDB;

CREATE TABLE approval_stage_assignments (
  tenant_id BIGINT NOT NULL,
  id BIGINT NOT NULL,
  participant_id BIGINT NOT NULL,
  revision_id BIGINT NOT NULL,
  sod_profile VARCHAR(24) NOT NULL,
  duty_group VARCHAR(16) NOT NULL,
  stage VARCHAR(20) NOT NULL,
  strict_key BIGINT GENERATED ALWAYS AS
    (IF(sod_profile='STRICT_3',participant_id,NULL)) STORED,
  PRIMARY KEY (tenant_id, id),
  UNIQUE KEY uq_strict_stage (tenant_id, revision_id, strict_key),
  CONSTRAINT ck_stage_group CHECK
    ((stage='MAKER' AND duty_group='PREPARE') OR
     (stage IN ('CHECKER','APPROVER') AND duty_group='REVIEW') OR
     (stage='PEER_ACCEPT' AND duty_group='PEER')),
  CONSTRAINT fk_stage_participant FOREIGN KEY
    (tenant_id, participant_id, revision_id, sod_profile, duty_group)
    REFERENCES approval_participants
    (tenant_id, id, revision_id, sod_profile, duty_group) ON DELETE RESTRICT
) ENGINE=InnoDB;

CREATE TABLE membership_invitations (
  tenant_id BIGINT NOT NULL,
  id BIGINT NOT NULL,
  normalized_email VARCHAR(190) NOT NULL,
  token_hash CHAR(64) NOT NULL,
  status VARCHAR(16) NOT NULL,
  pending_email_key VARCHAR(190) GENERATED ALWAYS AS
    (IF(status='PENDING',normalized_email,NULL)) STORED,
  PRIMARY KEY (tenant_id, id),
  UNIQUE KEY uq_invite_token (token_hash),
  UNIQUE KEY uq_invite_pending (tenant_id, pending_email_key)
) ENGINE=InnoDB;

CREATE TABLE leave_balance_entries (
  tenant_id BIGINT NOT NULL,
  id BIGINT NOT NULL,
  leave_type_id BIGINT NOT NULL,
  entry_kind VARCHAR(16) NOT NULL,
  leave_request_id BIGINT NULL,
  used_request_key BIGINT GENERATED ALWAYS AS
    (IF(entry_kind='USE',leave_request_id,NULL)) STORED,
  PRIMARY KEY (tenant_id, id),
  UNIQUE KEY uq_leave_use (tenant_id, leave_type_id, used_request_key),
  CONSTRAINT ck_leave_use_request CHECK
    (entry_kind <> 'USE' OR leave_request_id IS NOT NULL)
) ENGINE=InnoDB;

INSERT INTO memberships VALUES (1,10),(1,11),(1,12),(1,13);
INSERT INTO employee_bank_accounts VALUES
  (1,101,10,'VERIFIED'),(1,102,10,'VERIFIED'),(1,201,11,'VERIFIED');
INSERT INTO payroll_lines VALUES (1,301,401,1000,'VND',10,101);
INSERT INTO payment_obligations VALUES (1,501,301,401,1000,'VND',10,101);
INSERT INTO disbursement_orders VALUES (1,601,401,'VND',11,12,'DRAFT');
INSERT INTO approval_revisions (tenant_id,id,sod_profile,owner_membership_id,beneficiary_membership_id)
  VALUES (1,701,'SELF_EXCLUDED',10,11);
