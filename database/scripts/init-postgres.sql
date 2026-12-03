-- PostgreSQL Initialization Script for Production / Local Postgres
-- Run as superuser: psql -U postgres -f database/scripts/init-postgres.sql

CREATE USER autodev WITH PASSWORD 'autodev_secret';
CREATE DATABASE autodev OWNER autodev;
GRANT ALL PRIVILEGES ON DATABASE autodev TO autodev;
