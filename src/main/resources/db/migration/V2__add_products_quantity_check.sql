-- V2: update product constraint.
ALTER TABLE products
                          ADD CONSTRAINT ck_products_quantity_non_negative CHECK (quantity >= 0);