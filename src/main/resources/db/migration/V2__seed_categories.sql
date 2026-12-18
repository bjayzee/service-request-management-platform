-- Reference data: request categories. Categories are data (not a Java enum) and can be
-- extended or deactivated through later migrations or a controlled database operation.
INSERT INTO categories (name)
VALUES ('Accounts & Access'),
       ('Hardware'),
       ('Network & Connectivity'),
       ('Software'),
       ('Billing'),
       ('Other');
