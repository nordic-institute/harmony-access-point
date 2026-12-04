--  *********************************************************************
--  Update Database Script
--  *********************************************************************
--  Change Log: src/main/resources/db/changelog-harmony.xml and changelog-harmony-data.xml
--  *********************************************************************

--  Changeset src/main/resources/db/changelog-harmony.xml::HARMONY-3.0.0-tables::harmony
--  Harmony config store with its Envers audit table, and the identity establishment record
CREATE TABLE HARMONY_AP_CONFIG (ID_PK BIGINT AUTO_INCREMENT NOT NULL, DOMAIN_CODE VARCHAR(64) NOT NULL, PROPERTY_NAME VARCHAR(512) NOT NULL, PROPERTY_VALUE VARCHAR(4000) NOT NULL, CREATION_TIME timestamp DEFAULT (UTC_TIMESTAMP) NOT NULL, CREATED_BY VARCHAR(255) DEFAULT 'DOMIBUS' NOT NULL, MODIFICATION_TIME timestamp NULL, MODIFIED_BY VARCHAR(255) NULL, CONSTRAINT PK_HARMONY_AP_CONFIG PRIMARY KEY (ID_PK));

ALTER TABLE HARMONY_AP_CONFIG ADD CONSTRAINT UK_HARMONY_AP_CONFIG_KEY UNIQUE (DOMAIN_CODE, PROPERTY_NAME);

CREATE TABLE HARMONY_AP_CONFIG_AUD (ID_PK BIGINT NOT NULL, REV BIGINT NOT NULL, REVTYPE TINYINT NULL, DOMAIN_CODE VARCHAR(64) NULL, PROPERTY_NAME VARCHAR(512) NULL, PROPERTY_VALUE VARCHAR(4000) NULL, CONSTRAINT PK_HARMONY_AP_CONFIG_AUD PRIMARY KEY (ID_PK, REV));

ALTER TABLE HARMONY_AP_CONFIG_AUD ADD CONSTRAINT FK_HARMONY_AP_CONFIG_AUD_REV FOREIGN KEY (REV) REFERENCES TB_REV_INFO (ID) ON UPDATE RESTRICT ON DELETE RESTRICT;

CREATE INDEX IDX_FK_HARMONY_AP_CONFIG_AUD_REV ON HARMONY_AP_CONFIG_AUD(REV);

CREATE TABLE HARMONY_AP_PROVISIONED (NAME VARCHAR(100) NOT NULL, CREATED_AT datetime(6) NOT NULL, CREATED_BY VARCHAR(255) NOT NULL, CONSTRAINT PK_HARMONY_AP_PROVISIONED PRIMARY KEY (NAME));

--  Changeset src/main/resources/db/changelog-harmony-data.xml::HARMONY-3.0.0-config-store-lock::harmony
--  The configuration store's lock row. Its id is outside upstream's seeded sequence.
INSERT INTO TB_LOCK (ID_PK, LOCK_KEY) VALUES ('197001010000001001', 'harmony-config-store.lock');

--  Changeset src/main/resources/db/changelog-harmony-data.xml::HARMONY-3.0.0-encryption-key-creation-lock::harmony
--  The property-encryption key creation lock row. Its id is outside upstream's seeded sequence.
INSERT INTO TB_LOCK (ID_PK, LOCK_KEY) VALUES ('197001010000001002', 'harmony-encryption-key-creation.lock');

