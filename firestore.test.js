const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const {
  initializeTestEnvironment,
  assertSucceeds,
  assertFails,
} = require('@firebase/rules-unit-testing');

const PROJECT_ID = 'demo-azvi-rules-test';
const [HOST, PORT_STR] = (process.env.FIRESTORE_EMULATOR_HOST || '127.0.0.1:8085').split(':');
const PORT = Number(PORT_STR || 8085);

function validNewUser(uid, overrides = {}) {
  const past = new Date(Date.now() - 5000);
  return {
    userId: uid,
    shortId: 'AZVI123456',
    email: 'driver@example.com',
    mobile: '9876543210',
    planTier: 'FREE',
    planActive: false,
    freeRidesUsed: 0,
    bonusRidesAvailable: 0,
    bonusRidesUsed: 0,
    dailyAcceptedCount: 0,
    dailyAcceptedDate: '2026-12-12',
    referralCode: 'AZVI123456',
    monitoringEnabled: false,
    createdAt: past,
    updatedAt: past,
    ...overrides,
  };
}

function validAcceptedRide(uid, offerId = 'rapido_auto_101', overrides = {}) {
  const past = new Date(Date.now() - 3000);
  return {
    userId: uid,
    offerId,
    platform: 'RAPIDO',
    rideType: 'Auto',
    baseFareRupees: 45,
    addOnFareRupees: 10,
    effectiveFareRupees: 55,
    pickupKm: 1.5,
    tripKm: 2.6,
    rsPerKm: 21.15,
    rsPerHour: 240,
    pickupArea: 'Ausa Road',
    dropArea: 'Shivaji Chowk',
    confirmedAt: past,
    createdAt: past,
    ...overrides,
  };
}

function validLocationFilter(overrides = {}) {
  const past = new Date(Date.now() - 3000);
  return {
    enabled: true,
    city: 'Latur',
    preferredAreas: ['Ausa Road', 'MIDC'],
    blockedAreas: ['Barshi Road'],
    customAreas: [{ name: 'Stand', pointLabel: 'Bus Stand', radiusKm: 2.0 }],
    towardsDirection: 'Shivaji Chowk',
    towardsMaxKm: 8.0,
    updatedAt: past,
    ...overrides,
  };
}

let testEnv;

test.before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      host: HOST,
      port: PORT,
      rules: fs.readFileSync('firestore.rules', 'utf8'),
    },
  });
});

test.after(async () => {
  if (testEnv) await testEnv.cleanup();
});

test.beforeEach(async () => {
  await testEnv.clearFirestore();
});

test('unauthenticated requests are denied across all collections', async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection('users').doc('driver1').get());
  await assertFails(unauthDb.collection('users').doc('driver1').set(validNewUser('driver1')));
  await assertFails(
    unauthDb.collection('users').doc('driver1').collection('rides').doc('r1').get()
  );
  await assertFails(
    unauthDb.collection('users').doc('driver1').collection('settings').doc('location_filter').get()
  );
});

test('owner can create initial user account with exact initial defaults, and cross-user read/write fails', async () => {
  const driver1Db = testEnv.authenticatedContext('driver1').firestore();
  const driver2Db = testEnv.authenticatedContext('driver2').firestore();

  await assertSucceeds(driver1Db.collection('users').doc('driver1').set(validNewUser('driver1')));
  await assertSucceeds(driver1Db.collection('users').doc('driver1').get());

  // Cross-user get and list must fail
  await assertFails(driver2Db.collection('users').doc('driver1').get());
  await assertFails(driver1Db.collection('users').get());

  // Shadow key / extra key injection fails
  await assertFails(
    driver2Db.collection('users').doc('driver2').set(validNewUser('driver2', { admin: true }))
  );

  // Client inflating planActive or freeRidesUsed at creation fails
  await assertFails(
    driver2Db.collection('users').doc('driver2').set(validNewUser('driver2', { planActive: true }))
  );
  await assertFails(
    driver2Db.collection('users').doc('driver2').set(validNewUser('driver2', { bonusRidesAvailable: 50 }))
  );
});

test('owner can increment freeRidesUsed by +1 up to 7, but cannot change planActive or jump freeRidesUsed', async () => {
  const driver1Db = testEnv.authenticatedContext('driver1').firestore();
  const userRef = driver1Db.collection('users').doc('driver1');
  await assertSucceeds(userRef.set(validNewUser('driver1')));

  // Valid monitoring toggle + partial update
  await assertSucceeds(
    userRef.update({
      monitoringEnabled: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Valid +1 free ride increment & daily counter
  await assertSucceeds(
    userRef.update({
      freeRidesUsed: 1,
      dailyAcceptedCount: 1,
      dailyAcceptedDate: '2026-12-12',
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Cannot jump freeRidesUsed by +2 or exceed 7
  await assertFails(
    userRef.update({
      freeRidesUsed: 3,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Cannot self-activate paid plan or inflate bonusRidesAvailable
  await assertFails(
    userRef.update({
      planActive: true,
      planTier: 'PREMIUM_MONTH',
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    userRef.update({
      bonusRidesAvailable: 30,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test('owner can create and list accepted rides and referrals; cross-user denied', async () => {
  const driver1Db = testEnv.authenticatedContext('driver1').firestore();
  const driver2Db = testEnv.authenticatedContext('driver2').firestore();

  const rideRef = driver1Db
    .collection('users')
    .doc('driver1')
    .collection('rides')
    .doc('rapido_auto_101');
  await assertSucceeds(rideRef.set(validAcceptedRide('driver1')));

  // List query matching AzviRepository.observeAcceptedRides
  await assertSucceeds(
    driver1Db
      .collection('users')
      .doc('driver1')
      .collection('rides')
      .orderBy('createdAt', 'desc')
      .get()
  );

  // Cross-user cannot read or create ride under driver1
  await assertFails(
    driver2Db.collection('users').doc('driver1').collection('rides').get()
  );
  await assertFails(
    driver2Db
      .collection('users')
      .doc('driver1')
      .collection('rides')
      .doc('spoof')
      .set(validAcceptedRide('driver1'))
  );

  // Referral record must strictly have bonusRides == 3
  const refCol = driver1Db.collection('users').doc('driver1').collection('referrals');
  await assertSucceeds(
    refCol.doc('ref_FRIEND1').set({
      userId: 'driver1',
      friendCode: 'FRIEND1',
      friendLabel: 'Applied friend code',
      bonusRides: 3,
      status: 'PENDING',
      createdAt: new Date(Date.now() - 2000),
      updatedAt: new Date(Date.now() - 2000),
    })
  );
  await assertFails(
    refCol.doc('ref_BAD').set({
      userId: 'driver1',
      friendCode: 'FRIEND2',
      friendLabel: 'Bad bonus',
      bonusRides: 10,
      status: 'PENDING',
      createdAt: new Date(Date.now() - 2000),
      updatedAt: new Date(Date.now() - 2000),
    })
  );
});

test('location_filter doc enforces allowed settingId and field types', async () => {
  const driver1Db = testEnv.authenticatedContext('driver1').firestore();
  const settingsCol = driver1Db.collection('users').doc('driver1').collection('settings');

  await assertSucceeds(settingsCol.doc('location_filter').set(validLocationFilter()));
  await assertSucceeds(settingsCol.doc('location_filter').get());

  // Other setting doc IDs denied
  await assertFails(settingsCol.doc('other_doc').set(validLocationFilter()));
});
