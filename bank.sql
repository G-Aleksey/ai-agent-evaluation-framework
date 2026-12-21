BEGIN;
CREATE EXTENSION IF NOT EXISTS vector;
CREATE TABLE customers (id integer PRIMARY KEY, alias text NOT NULL);
CREATE TABLE accounts (
    id integer PRIMARY KEY,
    customer_id integer UNIQUE NOT NULL REFERENCES customers(id),
    balance numeric(15,2) NOT NULL,
    currency char(3) NOT NULL
);
CREATE TABLE transactions (
    id integer PRIMARY KEY,
    account_id integer NOT NULL REFERENCES accounts(id),
    amount numeric(15,2) NOT NULL,
    description text NOT NULL
);
INSERT INTO customers VALUES (1,'Alice'), (2,'Bob');
INSERT INTO accounts VALUES (101,1,5000.00,'PLN'), (202,2,815.25,'PLN');
INSERT INTO transactions VALUES
    (1,101,5050.00,'Deposit'), (2,101,-50.00,'Groceries'),
    (3,202,815.25,'Payroll');
\getenv reader_password BANK_DB_PASSWORD
CREATE ROLE bank_reader LOGIN PASSWORD :'reader_password';
GRANT SELECT ON customers, accounts, transactions TO bank_reader;
COMMIT;
