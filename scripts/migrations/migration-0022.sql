ALTER TABLE login_codes
    ADD COLUMN permission VARCHAR(32) NOT NULL;
UPDATE login_codes SET permission = 'Write';
ALTER TABLE login_codes
    ALTER permission SET NOT NULL;

ALTER TABLE login_codes
    DROP CONSTRAINT login_codes_pkey;
ALTER TABLE login_codes
    ADD CONSTRAINT login_codes_pkey PRIMARY KEY (email, permission);

ALTER TABLE tokens
    ADD COLUMN permission VARCHAR(32);
UPDATE tokens SET permission = 'Write';
ALTER TABLE tokens
    ALTER permission SET NOT NULL;
