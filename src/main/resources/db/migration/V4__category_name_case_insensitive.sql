-- Category names are unique regardless of case ("Hardware" and "hardware" are the same category).
ALTER TABLE categories DROP CONSTRAINT uk_categories_name;
CREATE UNIQUE INDEX uk_categories_name_ci ON categories (lower(name));
