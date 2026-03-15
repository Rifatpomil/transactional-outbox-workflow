# Order Dashboard

A single-page dashboard for the Order Service with AI-powered features.

## Features

- **Overview**: Order stats (total, pending, confirmed, cancelled), AI-generated summary, 7-day demand forecast
- **Orders**: Search and list recent orders (with smart search via `/ai/search`)
- **AI Insights**: Recommendations (frequently bought together), anomaly detection, smart search

## Running

1. Start the order service (and optionally the fulfillment service and Postgres).
2. Open `http://localhost:8081/` in a browser.

The dashboard is served as static resources from the order service; no separate frontend build is required.
