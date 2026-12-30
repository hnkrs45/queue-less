/**
 * Makes the signing keys for a deployment: the sign-in (JWT) key pair and the phone alert (VAPID) key pair.
 * Run it yourself and paste each value into your hosting dashboard. Never commit the output.
 *
 *   node scripts/generate-keys.mjs
 *
 * Make them once. New JWT keys sign everyone out; new VAPID keys cancel every phone's alerts.
 */
import { generateKeyPairSync } from 'node:crypto'

const jwt = generateKeyPairSync('rsa', {
  modulusLength: 2048,
  publicKeyEncoding: { type: 'spki', format: 'pem' },
  privateKeyEncoding: { type: 'pkcs8', format: 'pem' },
})
const vapid = generateKeyPairSync('ec', { namedCurve: 'P-256' }).privateKey.export({ format: 'jwk' })
const point = Buffer.concat([Buffer.from([4]), Buffer.from(vapid.x, 'base64url'), Buffer.from(vapid.y, 'base64url')])
const oneLine = (pem) => pem.trim().replaceAll('\n', '\\n')

console.log(`JWT_PRIVATE_KEY_PEM=${oneLine(jwt.privateKey)}\n`)
console.log(`JWT_PUBLIC_KEY_PEM=${oneLine(jwt.publicKey)}\n`)
console.log(`VAPID_PUBLIC_KEY=${point.toString('base64url')}`)
console.log(`VAPID_PRIVATE_KEY=${vapid.d}`)
