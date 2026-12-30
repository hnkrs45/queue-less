import { defineConfig, devices } from '@playwright/test'
import { generateKeyPairSync } from 'node:crypto'

// Starts its own backend and frontend, on their own ports and on the test schema, so a running
// development copy is never touched. Needs the same TEST_DB_* variables as the backend tests.
export const MAIL_PORT = 8099
export const API = 'http://localhost:8090'
export const ADMIN = { email: 'admin@e2e.local', password: 'e2e-admin-password' }
const WEB = 'http://localhost:5190'

const schema = process.env.TEST_DB_SCHEMA || 'queueless_test'
const vapid = generateKeyPairSync('ec', { namedCurve: 'P-256' }).privateKey.export({ format: 'jwk' })
const point = Buffer.concat([Buffer.from([4]), Buffer.from(vapid.x!, 'base64url'), Buffer.from(vapid.y!, 'base64url')])

export default defineConfig({
  testDir: './e2e',
  fullyParallel: false,
  workers: 1,
  retries: 0,
  reporter: 'list',
  use: {
    baseURL: WEB,
    permissions: [], // Notifications denied
    trace: 'retain-on-failure',
  },
  projects: [
    {
      name: 'chromium',
      testIgnore: 'push.spec.ts',
      use: { ...devices['Desktop Chrome'], viewport: { width: 360, height: 740 } },
    },
    {
      // The default headless build always refuses notifications; the full Chromium build can show them.
      name: 'notifications',
      testMatch: 'push.spec.ts',
      use: { ...devices['Desktop Chrome'], channel: 'chromium' },
    },
  ],
  webServer: [
    {
      command:
        '../backend/mvnw -f ../backend/pom.xml -q -B spring-boot:test-run -Dspring-boot.run.main-class=com.queueless.support.E2eApplication',
      url: `${API}/health`,
      timeout: 180_000,
      reuseExistingServer: false,
      env: {
        PORT: '8090',
        TEST_DB_SCHEMA: schema,
        DB_URL:
          process.env.TEST_DB_URL ||
          `jdbc:mysql://127.0.0.1:3306/${schema}?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true&allowPublicKeyRetrieval=true&useSSL=false`,
        DB_USERNAME: process.env.TEST_DB_USERNAME || 'queueless_app',
        DB_PASSWORD: process.env.TEST_DB_PASSWORD || '',
        CORS_ALLOWED_ORIGIN: WEB,
        PUBLIC_APP_URL: WEB,
        SEED_ADMIN_EMAIL: ADMIN.email,
        SEED_ADMIN_PASSWORD: ADMIN.password,
        // Email goes to a stand-in started by the alert test, never to a real provider.
        BREVO_API_KEY: 'e2e-only',
        BREVO_API_URL: `http://127.0.0.1:${MAIL_PORT}/`,
        ALERT_EMAIL_FROM: 'desk@e2e.local',
        VAPID_PUBLIC_KEY: point.toString('base64url'),
        VAPID_PRIVATE_KEY: vapid.d!,
        VAPID_SUBJECT: 'mailto:desk@e2e.local',
      },
    },
    {
      command: 'npx vite --port 5190 --strictPort',
      url: WEB,
      reuseExistingServer: false,
      env: { BACKEND_URL: API },
    },
  ],
})
