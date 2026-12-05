--  *********************************************************************
--  Scheduler Schema realignment: legacy form to 1.0.0 layout
--  *********************************************************************
--  Runs only on upgrade from 2.x where QRTZ_* tables already exist in
--  the legacy Domibus-flavor (BIT booleans, CALENDAR_BLOB column,
--  4-column PK on QRTZ_SCHEDULER_STATE, VARCHAR(200) identifiers).
--  Brings them to the 1.0.0 layout produced by
--  scheduler-1.0.0-snapshot.sql on fresh installs.
--
--  Gated by a preCondition on QRTZ_CALENDARS.CALENDAR_BLOB existence: if
--  the column is absent, the changeset is marked as run without executing.
--  *********************************************************************

-- Disable FK checks for the duration of the column type changes: several
-- identifier columns are referenced by foreign keys, and width changes on
-- both sides must happen without intermediate consistency violations.
-- Enforce strict mode so any data truncation (e.g. an identifier longer
-- than 190 chars after the narrowing) aborts the changeset cleanly.
SET FOREIGN_KEY_CHECKS = 0;
SET SESSION sql_mode = CONCAT(@@SESSION.sql_mode, ',STRICT_ALL_TABLES');

-- ---------------------------------------------------------------------------
-- Group 1: convert BIT(1) booleans to VARCHAR(1) via direct MODIFY.
-- Both MySQL 8 and MariaDB 11 cast BIT(1) to VARCHAR(1) by writing the
-- decimal representation of the bit value as an ASCII string: bit 1 becomes
-- '1' (byte 0x31), bit 0 becomes '0' (byte 0x30), NULL stays NULL. This is
-- exactly the wire format Quartz's StdJDBCDelegate produces when binding
-- parameters via PreparedStatement.setBoolean() against a VARCHAR(1) column.
--
-- Using direct MODIFY (instead of an ADD staging column / UPDATE / DROP
-- original / RENAME staging sequence) is required to keep the indexes that
-- include these columns intact: DROP COLUMN auto-rebuilds any index that
-- references the dropped column, stripping it from the index definition and
-- leaving a degraded post-state. Direct MODIFY rewrites the column in place
-- without disturbing index metadata.
--
-- These columns do not participate in foreign keys, so MariaDB's
-- ER_FK_COLUMN_CANNOT_CHANGE (1832) does not apply here.
-- ---------------------------------------------------------------------------

ALTER TABLE QRTZ_JOB_DETAILS
  MODIFY IS_DURABLE        VARCHAR(1) NOT NULL,
  MODIFY IS_NONCONCURRENT  VARCHAR(1) NOT NULL,
  MODIFY IS_UPDATE_DATA    VARCHAR(1) NOT NULL,
  MODIFY REQUESTS_RECOVERY VARCHAR(1) NOT NULL;

ALTER TABLE QRTZ_FIRED_TRIGGERS
  MODIFY IS_NONCONCURRENT  VARCHAR(1) NULL,
  MODIFY REQUESTS_RECOVERY VARCHAR(1) NULL;

ALTER TABLE QRTZ_SIMPROP_TRIGGERS
  MODIFY BOOL_PROP_1 VARCHAR(1) NULL,
  MODIFY BOOL_PROP_2 VARCHAR(1) NULL;

-- ---------------------------------------------------------------------------
-- Group 2: rename QRTZ_CALENDARS.CALENDAR_BLOB to CALENDAR (upstream name)
-- and narrow CALENDAR_NAME to VARCHAR(190).
-- The legacy CALENDAR_BLOB name was a Domibus departure that left
-- StdJDBCDelegate calendar inserts broken. Renaming aligns runtime SQL.
-- ---------------------------------------------------------------------------

ALTER TABLE QRTZ_CALENDARS
  CHANGE COLUMN CALENDAR_BLOB CALENDAR BLOB NOT NULL,
  MODIFY CALENDAR_NAME VARCHAR(190) NOT NULL;

-- ---------------------------------------------------------------------------
-- Group 3: rebuild QRTZ_SCHEDULER_STATE primary key.
-- The legacy PK is (SCHED_NAME, INSTANCE_NAME, LAST_CHECKIN_TIME,
-- CHECKIN_INTERVAL). The upstream PK is (SCHED_NAME, INSTANCE_NAME).
-- Defensive cleanup of any duplicate (SCHED_NAME, INSTANCE_NAME) rows: in
-- normal operation each instance has a single row updated on checkin, but
-- the wider PK would have allowed duplicates in pathological cases.
-- ---------------------------------------------------------------------------

DELETE s1 FROM QRTZ_SCHEDULER_STATE s1
  INNER JOIN QRTZ_SCHEDULER_STATE s2
  ON s1.SCHED_NAME = s2.SCHED_NAME
    AND s1.INSTANCE_NAME = s2.INSTANCE_NAME
    AND s1.LAST_CHECKIN_TIME < s2.LAST_CHECKIN_TIME;

ALTER TABLE QRTZ_SCHEDULER_STATE
  DROP PRIMARY KEY,
  MODIFY INSTANCE_NAME VARCHAR(190) NOT NULL,
  ADD PRIMARY KEY (SCHED_NAME, INSTANCE_NAME);

-- ---------------------------------------------------------------------------
-- Group 4: narrow identifier columns from VARCHAR(200) to VARCHAR(190).
-- 190 is the safe utf8mb4 + InnoDB index width without innodb_large_prefix.
-- If any existing row has an identifier longer than 190 characters, strict
-- mode aborts the ALTER and the operator must investigate before retrying.
--
-- MariaDB raises ER_FK_COLUMN_CANNOT_CHANGE (1832) on any MODIFY of a
-- column that participates in a foreign key, regardless of
-- FOREIGN_KEY_CHECKS or ALGORITHM. The legacy FKs from Domibus Liquibase
-- (FK_BLOB_TRIGGERS, FK_CRON_TRIGGERS, FK_SIMPLE_TRIGGERS,
-- FK_SIMPROP_TRIGGERS, FK_TRIGGERS) all reference columns narrowed in
-- this group, so we drop them here and recreate them with VARCHAR(190)
-- endpoints once the narrowing is done. The recreated FKs are unnamed,
-- matching the upstream Quartz tables_mysql_innodb.sql form that the
-- fresh-install path produces (InnoDB auto-names them QRTZ_*_ibfk_1).
-- ---------------------------------------------------------------------------

ALTER TABLE QRTZ_BLOB_TRIGGERS    DROP FOREIGN KEY FK_BLOB_TRIGGERS;
ALTER TABLE QRTZ_CRON_TRIGGERS    DROP FOREIGN KEY FK_CRON_TRIGGERS;
ALTER TABLE QRTZ_SIMPLE_TRIGGERS  DROP FOREIGN KEY FK_SIMPLE_TRIGGERS;
ALTER TABLE QRTZ_SIMPROP_TRIGGERS DROP FOREIGN KEY FK_SIMPROP_TRIGGERS;
ALTER TABLE QRTZ_TRIGGERS         DROP FOREIGN KEY FK_TRIGGERS;

ALTER TABLE QRTZ_BLOB_TRIGGERS
  MODIFY TRIGGER_NAME VARCHAR(190) NOT NULL,
  MODIFY TRIGGER_GROUP VARCHAR(190) NOT NULL;

ALTER TABLE QRTZ_CRON_TRIGGERS
  MODIFY TRIGGER_NAME VARCHAR(190) NOT NULL,
  MODIFY TRIGGER_GROUP VARCHAR(190) NOT NULL;

ALTER TABLE QRTZ_FIRED_TRIGGERS
  MODIFY TRIGGER_NAME VARCHAR(190) NOT NULL,
  MODIFY TRIGGER_GROUP VARCHAR(190) NOT NULL,
  MODIFY INSTANCE_NAME VARCHAR(190) NOT NULL,
  MODIFY JOB_NAME VARCHAR(190) NULL,
  MODIFY JOB_GROUP VARCHAR(190) NULL;

ALTER TABLE QRTZ_JOB_DETAILS
  MODIFY JOB_NAME VARCHAR(190) NOT NULL,
  MODIFY JOB_GROUP VARCHAR(190) NOT NULL;

ALTER TABLE QRTZ_PAUSED_TRIGGER_GRPS
  MODIFY TRIGGER_GROUP VARCHAR(190) NOT NULL;

ALTER TABLE QRTZ_SIMPLE_TRIGGERS
  MODIFY TRIGGER_NAME VARCHAR(190) NOT NULL,
  MODIFY TRIGGER_GROUP VARCHAR(190) NOT NULL;

ALTER TABLE QRTZ_SIMPROP_TRIGGERS
  MODIFY TRIGGER_NAME VARCHAR(190) NOT NULL,
  MODIFY TRIGGER_GROUP VARCHAR(190) NOT NULL;

ALTER TABLE QRTZ_TRIGGERS
  MODIFY TRIGGER_NAME VARCHAR(190) NOT NULL,
  MODIFY TRIGGER_GROUP VARCHAR(190) NOT NULL,
  MODIFY JOB_NAME VARCHAR(190) NOT NULL,
  MODIFY JOB_GROUP VARCHAR(190) NOT NULL,
  MODIFY CALENDAR_NAME VARCHAR(190) NULL;

ALTER TABLE QRTZ_BLOB_TRIGGERS
  ADD FOREIGN KEY (SCHED_NAME, TRIGGER_NAME, TRIGGER_GROUP)
  REFERENCES QRTZ_TRIGGERS (SCHED_NAME, TRIGGER_NAME, TRIGGER_GROUP)
  ON UPDATE NO ACTION ON DELETE NO ACTION;

ALTER TABLE QRTZ_CRON_TRIGGERS
  ADD FOREIGN KEY (SCHED_NAME, TRIGGER_NAME, TRIGGER_GROUP)
  REFERENCES QRTZ_TRIGGERS (SCHED_NAME, TRIGGER_NAME, TRIGGER_GROUP)
  ON UPDATE NO ACTION ON DELETE NO ACTION;

ALTER TABLE QRTZ_SIMPLE_TRIGGERS
  ADD FOREIGN KEY (SCHED_NAME, TRIGGER_NAME, TRIGGER_GROUP)
  REFERENCES QRTZ_TRIGGERS (SCHED_NAME, TRIGGER_NAME, TRIGGER_GROUP)
  ON UPDATE NO ACTION ON DELETE NO ACTION;

ALTER TABLE QRTZ_SIMPROP_TRIGGERS
  ADD FOREIGN KEY (SCHED_NAME, TRIGGER_NAME, TRIGGER_GROUP)
  REFERENCES QRTZ_TRIGGERS (SCHED_NAME, TRIGGER_NAME, TRIGGER_GROUP)
  ON UPDATE NO ACTION ON DELETE NO ACTION;

ALTER TABLE QRTZ_TRIGGERS
  ADD FOREIGN KEY (SCHED_NAME, JOB_NAME, JOB_GROUP)
  REFERENCES QRTZ_JOB_DETAILS (SCHED_NAME, JOB_NAME, JOB_GROUP)
  ON UPDATE NO ACTION ON DELETE NO ACTION;

-- ---------------------------------------------------------------------------
-- Group 5: add the redundant-with-PK index on QRTZ_BLOB_TRIGGERS that
-- upstream Quartz declares inline. Kept for parity with the fresh-install
-- schema, even though InnoDB already covers the same columns via the PK.
-- ---------------------------------------------------------------------------

ALTER TABLE QRTZ_BLOB_TRIGGERS
  ADD INDEX (SCHED_NAME, TRIGGER_NAME, TRIGGER_GROUP);

SET FOREIGN_KEY_CHECKS = 1;
