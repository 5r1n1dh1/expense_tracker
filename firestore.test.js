const test = require('node:test');
const fs = require('node:fs');
const {
  initializeTestEnvironment,
  assertSucceeds,
  assertFails,
} = require('@firebase/rules-unit-testing');

const PROJECT_ID = 'kharch-rules-test';
const RULES = fs.readFileSync('firestore.rules', 'utf8');

let testEnv;

test.before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules: RULES,
      host: '127.0.0.1',
      port: 8085,
    },
  });
});

test.after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

test.beforeEach(async () => {
  await testEnv.clearFirestore();
});

function validWorkspace(wid, memberUids) {
  return {
    id: wid,
    name: 'Family Ledger',
    memberUids,
    createdAt: 1700000000000,
    schemaVersion: 1,
  };
}

function validExpense(id, authorUid) {
  return {
    id,
    name: 'Groceries',
    amountPaise: 45000,
    kind: 'EXPENSE',
    currencyCode: 'INR',
    categoryId: 'sys_groceries',
    dateEpochDay: 19800,
    createdAt: 1700000000000,
    updatedAt: 1700000001000,
    authorUid,
  };
}

function validCategory(id) {
  return {
    id,
    name: 'Coffee',
    iconKey: 'dining',
    colorToken: 'catDining',
    sortOrder: 15,
    isSystem: false,
    isHidden: false,
    updatedAt: 1700000001000,
  };
}

test('unauthenticated clients cannot read or write workspaces or expenses', async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection('workspaces').doc('w1').set(validWorkspace('w1', ['alice']));
    await db.collection('workspaces').doc('w1').collection('expenses').doc('e1').set(validExpense('e1', 'alice'));
  });

  const anon = testEnv.unauthenticatedContext().firestore();
  await assertFails(anon.collection('workspaces').doc('w1').get());
  await assertFails(anon.collection('workspaces').doc('w1').set(validWorkspace('w1', ['anon'])));
  await assertFails(anon.collection('workspaces').doc('w1').collection('expenses').doc('e1').get());
});

test('authenticated user can create workspace, list own workspaces, and manage expenses/categories', async () => {
  const alice = testEnv.authenticatedContext('alice').firestore();
  await assertSucceeds(alice.collection('workspaces').doc('w1').set(validWorkspace('w1', ['alice'])));
  await assertSucceeds(
    alice.collection('workspaces').where('memberUids', 'array-contains', 'alice').get(),
  );
  await assertSucceeds(
    alice.collection('workspaces').doc('w1').collection('expenses').doc('e1').set(validExpense('e1', 'alice')),
  );
  await assertSucceeds(
    alice.collection('workspaces').doc('w1').collection('categories').doc('c1').set(validCategory('c1')),
  );
  await assertSucceeds(
    alice.collection('workspaces').doc('w1').collection('meta').doc('sync').set({
      lastPulledAt: 1700000001000,
      lastPushAt: 1700000001000,
      lastCategoryPushAt: 1700000001000,
      lastSweepAt: 0,
    }),
  );
  await assertSucceeds(
    alice
      .collection('workspaces')
      .doc('w1')
      .collection('expenses')
      .where('updatedAt', '>', 0)
      .orderBy('updatedAt')
      .get(),
  );
});

test('non-members cannot read or write another workspace expenses, categories, or meta', async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection('workspaces').doc('w1').set(validWorkspace('w1', ['alice']));
    await db.collection('workspaces').doc('w1').collection('expenses').doc('e1').set(validExpense('e1', 'alice'));
  });

  const mallory = testEnv.authenticatedContext('mallory').firestore();
  await assertFails(mallory.collection('workspaces').get());
  await assertFails(mallory.collection('workspaces').doc('w1').collection('expenses').doc('e1').get());
  await assertFails(
    mallory.collection('workspaces').doc('w1').collection('expenses').doc('e2').set(validExpense('e2', 'mallory')),
  );
  await assertFails(
    mallory.collection('workspaces').doc('w1').collection('categories').doc('c1').set(validCategory('c1')),
  );
  await assertFails(
    mallory.collection('workspaces').doc('w1').collection('meta').doc('sync').get(),
  );
});

test('second Google account can self-join by workspace ID and then read/write shared expenses', async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection('workspaces').doc('w1').set(validWorkspace('w1', ['alice']));
  });

  const bob = testEnv.authenticatedContext('bob').firestore();
  await assertSucceeds(bob.collection('workspaces').doc('w1').get());

  // Cannot hijack name or remove alice while self-joining.
  await assertFails(
    bob.collection('workspaces').doc('w1').update({ name: 'Hijacked', memberUids: ['alice', 'bob'] }),
  );
  await assertFails(
    bob.collection('workspaces').doc('w1').update({ memberUids: ['bob'] }),
  );

  // Valid self-join appending only bob's uid succeeds.
  await assertSucceeds(
    bob.collection('workspaces').doc('w1').update({ memberUids: ['alice', 'bob'] }),
  );

  // Now bob can write and read shared expenses.
  await assertSucceeds(
    bob.collection('workspaces').doc('w1').collection('expenses').doc('e2').set(validExpense('e2', 'bob')),
  );
  await assertSucceeds(
    bob.collection('workspaces').doc('w1').collection('expenses').doc('e2').get(),
  );

  // Existing member alice can remove bob, but cannot empty memberUids.
  const alice = testEnv.authenticatedContext('alice').firestore();
  await assertSucceeds(
    alice.collection('workspaces').doc('w1').update({ memberUids: ['alice'] }),
  );
  await assertFails(
    alice.collection('workspaces').doc('w1').update({ memberUids: [] }),
  );
});

test('schema validation rejects malformed expenses and categories', async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection('workspaces').doc('w1').set(validWorkspace('w1', ['alice']));
  });

  const alice = testEnv.authenticatedContext('alice').firestore();
  await assertFails(
    alice
      .collection('workspaces')
      .doc('w1')
      .collection('expenses')
      .doc('bad1')
      .set({ ...validExpense('bad1', 'alice'), amountPaise: -100 }),
  );
  await assertFails(
    alice
      .collection('workspaces')
      .doc('w1')
      .collection('expenses')
      .doc('bad2')
      .set({ ...validExpense('bad2', 'alice'), kind: 'INVALID' }),
  );
  await assertFails(
    alice
      .collection('workspaces')
      .doc('w1')
      .collection('categories')
      .doc('badCat')
      .set({ ...validCategory('badCat'), name: '' }),
  );
});
