const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_101";
const BOB_UID = "bob_uid_202";
const CAROL_UID = "carol_uid_303";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

function validListingPayload(ownerId, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    ownerId,
    ownerName: "Alice Studio",
    title: "Corner Bakery & Cafe",
    description: "Fresh artisan sourdough, croissants, and specialty coffee open daily.",
    category: "food",
    priceLabel: "From $4",
    areaName: "Indiranagar 12th Main",
    contactInfo: "+1 555-0199",
    latitude: 12.9716,
    longitude: 77.5946,
    status: "active",
    ratingSum: 0,
    ratingCount: 0,
    averageRating: 0,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

test("Unauthenticated user: cannot read or write any collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("listings").where("status", "==", "active").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb.collection("listings").doc("ad_1").set(validListingPayload(ALICE_UID))
  );
});

test("User profile: owner can create/read/update own profile; cross-user & listing denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      city: "Bengaluru",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(aliceDb.collection("users").get());

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      displayName: "Alice M.",
      city: "Koramangala",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject ghost field & createdAt tampering
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Listings: owner create, partial update, status toggle, and query alignment", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  // Create active listing (no @DocumentId `id` field)
  await assertSucceeds(
    aliceDb.collection("listings").doc("ad_bakery").set(validListingPayload(ALICE_UID))
  );

  // Reject extra `id` field or non-zero initial ratings
  await assertFails(
    aliceDb.collection("listings").doc("ad_bad_id").set(validListingPayload(ALICE_UID, { id: "ad_bad_id" }))
  );
  await assertFails(
    aliceDb.collection("listings").doc("ad_spoof_rating").set(
      validListingPayload(ALICE_UID, { ratingCount: 10, ratingSum: 50, averageRating: 5 })
    )
  );
  // Reject future timestamp
  await assertFails(
    aliceDb.collection("listings").doc("ad_future").set(
      validListingPayload(ALICE_UID, { createdAt: new Date(Date.now() + 60000) })
    )
  );

  // Public active query succeeds for Bob; unfiltered query fails
  await assertSucceeds(bobDb.collection("listings").where("status", "==", "active").get());
  await assertFails(bobDb.collection("listings").get());

  // Owner query succeeds for Alice
  await assertSucceeds(aliceDb.collection("listings").where("ownerId", "==", ALICE_UID).get());

  // Bob cannot edit or delete Alice's ad
  await assertFails(
    bobDb.collection("listings").doc("ad_bakery").update({
      title: "Hijacked Shop",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(bobDb.collection("listings").doc("ad_bakery").delete());

  // Alice can update and pause her ad, and once paused Bob cannot read it
  await assertSucceeds(
    aliceDb.collection("listings").doc("ad_bakery").update({
      status: "paused",
      priceLabel: "From $3.50",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(bobDb.collection("listings").doc("ad_bakery").get());

  // Alice cannot inflate her own rating via owner update
  await assertFails(
    aliceDb.collection("listings").doc("ad_bakery").update({
      ratingCount: 5,
      ratingSum: 25,
      averageRating: 5,
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Reviews: atomic batch create/update/delete updates listing aggregates and enforces anti-self-review", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const carolDb = testEnv.authenticatedContext(CAROL_UID).firestore();
  const now = new Date(Date.now() - 3000);

  await assertSucceeds(
    aliceDb.collection("listings").doc("ad_tuition").set(
      validListingPayload(ALICE_UID, {
        category: "tuition",
        title: "Math & Physics Academy",
        priceLabel: "$30/hr",
      })
    )
  );

  // Owner cannot review own listing
  await assertFails(
    aliceDb.collection("listings").doc("ad_tuition").collection("reviews").doc(ALICE_UID).set({
      listingId: "ad_tuition",
      authorId: ALICE_UID,
      authorName: "Alice",
      rating: 5,
      comment: "Best classes ever!",
      visibility: "public",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Bob creates review + updates aggregate atomically via batch
  const bobBatch = bobDb.batch();
  const bobReviewRef = bobDb.collection("listings").doc("ad_tuition").collection("reviews").doc(BOB_UID);
  const listingRefBob = bobDb.collection("listings").doc("ad_tuition");
  bobBatch.set(bobReviewRef, {
    listingId: "ad_tuition",
    authorId: BOB_UID,
    authorName: "Bob",
    rating: 5,
    comment: "Great explanations and clear practice sheets.",
    visibility: "public",
    createdAt: now,
    updatedAt: now,
  });
  bobBatch.update(listingRefBob, {
    ratingSum: 5,
    ratingCount: 1,
    averageRating: 5.0,
    updatedAt: new Date(Date.now() - 1000),
  });
  await assertSucceeds(bobBatch.commit());

  // Public review query aligned with rules succeeds; unfiltered fails
  await assertSucceeds(
    carolDb.collection("listings").doc("ad_tuition").collection("reviews")
      .where("visibility", "==", "public").get()
  );
  await assertFails(
    carolDb.collection("listings").doc("ad_tuition").collection("reviews").get()
  );

  // Bob updates his review from 5 -> 3 atomically
  const bobUpdateBatch = bobDb.batch();
  bobUpdateBatch.update(bobReviewRef, {
    rating: 3,
    comment: "Good pace, could use more weekend slots.",
    updatedAt: new Date(Date.now() - 500),
  });
  bobUpdateBatch.update(listingRefBob, {
    ratingSum: 3,
    ratingCount: 1,
    averageRating: 3.0,
    updatedAt: new Date(Date.now() - 500),
  });
  await assertSucceeds(bobUpdateBatch.commit());

  // Carol cannot delete Bob's review
  await assertFails(
    carolDb.collection("listings").doc("ad_tuition").collection("reviews").doc(BOB_UID).delete()
  );

  // Bob deletes his review + decrements aggregate atomically
  const bobDeleteBatch = bobDb.batch();
  bobDeleteBatch.delete(bobReviewRef);
  bobDeleteBatch.update(listingRefBob, {
    ratingSum: 0,
    ratingCount: 0,
    averageRating: 0,
    updatedAt: new Date(Date.now() - 200),
  });
  await assertSucceeds(bobDeleteBatch.commit());
});

test("Bookmarks: user-private CRUD scoped to owner UID", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("listings").doc("ad_sports").set(
      validListingPayload(ALICE_UID, { category: "sports", title: "City Turf Football" })
    )
  );

  await assertSucceeds(
    bobDb.collection("users").doc(BOB_UID).collection("bookmarks").doc("ad_sports").set({
      listingId: "ad_sports",
      createdAt: now,
    })
  );
  await assertSucceeds(bobDb.collection("users").doc(BOB_UID).collection("bookmarks").get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("bookmarks").get());
  await assertSucceeds(
    bobDb.collection("users").doc(BOB_UID).collection("bookmarks").doc("ad_sports").delete()
  );
});

test("Listing media chunks: owner can upload/delete compressed chunks; non-owner write & unfiltered query denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("listings").doc("ad_video").set(
      validListingPayload(ALICE_UID, {
        hasVideo: true,
        videoDurationMs: 6500,
        videoChunkCount: 1,
      })
    )
  );

  // Owner uploads chunk_0
  await assertSucceeds(
    aliceDb.collection("listings").doc("ad_video").collection("media").doc("chunk_0").set({
      listingId: "ad_video",
      ownerId: ALICE_UID,
      chunkIndex: 0,
      dataBase64: "AAAAIGZ0eXBpc29t",
      visibility: "public",
      createdAt: now,
    })
  );

  // Bob cannot upload or delete Alice's media chunk
  await assertFails(
    bobDb.collection("listings").doc("ad_video").collection("media").doc("chunk_1").set({
      listingId: "ad_video",
      ownerId: BOB_UID,
      chunkIndex: 1,
      dataBase64: "AAAAIGZ0eXBpc29t",
      visibility: "public",
      createdAt: now,
    })
  );
  await assertFails(
    bobDb.collection("listings").doc("ad_video").collection("media").doc("chunk_0").delete()
  );

  // Public query aligned with rules succeeds; unfiltered fails
  await assertSucceeds(
    bobDb.collection("listings").doc("ad_video").collection("media")
      .where("visibility", "==", "public").get()
  );
  await assertFails(
    bobDb.collection("listings").doc("ad_video").collection("media").get()
  );

  // Owner can delete chunk_0
  await assertSucceeds(
    aliceDb.collection("listings").doc("ad_video").collection("media").doc("chunk_0").delete()
  );
});

