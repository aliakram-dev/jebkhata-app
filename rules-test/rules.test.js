// Checks firestore.rules against the real Firestore emulator. Runs on GitHub with every build.
import { after, before, beforeEach, test } from 'node:test';
import { readFileSync } from 'node:fs';
import { assertFails, assertSucceeds, initializeTestEnvironment } from '@firebase/rules-unit-testing';
import {
  arrayUnion, collection, deleteDoc, doc, FieldPath, getDoc, getDocs, serverTimestamp, setDoc, updateDoc, writeBatch,
} from 'firebase/firestore';

let env;
const CODE = 'ABCDEFGHJK';
const DAY = 24 * 60 * 60 * 1000;
const db = (uid) => env.authenticatedContext(uid).firestore();
const entry = (by, more = {}) => ({
  by, byGave: true, amount: 500, reason: 'lunch', date: '2026-12-20', createdAt: 1, deleted: false, disputed: false, ...more,
});
const newKhata = (uid) => ({ members: [uid], names: { [uid]: 'Ali' }, createdBy: uid, createdAt: serverTimestamp(), closed: false });
const invite = (from, more = {}) => ({ khataId: 'k', from, fromName: 'Ali', expiresAt: Date.now() + 7 * DAY, ...more });
const join = (uid, code = CODE) => updateDoc(
  doc(db(uid), 'khatas/k'), new FieldPath('members'), arrayUnion(uid), new FieldPath('names', uid), 'Bilal', new FieldPath('joinCode'), code,
);
const e = (uid, id) => doc(db(uid), `khatas/k/entries/${id}`);

/** Ali starts a khata with one entry and an invite. */
async function start() {
  await assertSucceeds(setDoc(doc(db('ali'), 'khatas/k'), newKhata('ali')));
  await assertSucceeds(setDoc(e('ali', 'a1'), entry('ali')));
  await assertSucceeds(setDoc(doc(db('ali'), `invites/${CODE}`), invite('ali')));
}
async function connected() {
  await start();
  await assertSucceeds(join('bilal'));
}

before(async () => {
  env = await initializeTestEnvironment({
    projectId: 'demo-jebkhata', firestore: { rules: readFileSync(new URL('../firestore.rules', import.meta.url), 'utf8') },
  });
});
beforeEach(() => env.clearFirestore());
after(() => env.cleanup());

test('own data is private', async () => {
  await assertSucceeds(setDoc(doc(db('ali'), 'users/ali/txns/1'), { amount: 5 }));
  await assertFails(getDoc(doc(db('bilal'), 'users/ali/txns/1')));
  await assertFails(getDoc(doc(env.unauthenticatedContext().firestore(), 'users/ali')));
});

test('two people join and both add entries', async () => {
  await connected();
  await assertSucceeds(getDocs(collection(db('bilal'), 'khatas/k/entries')));
  await assertSucceeds(setDoc(e('bilal', 'b1'), entry('bilal')));
  await assertSucceeds(getDoc(e('ali', 'b1')));
});

test('a long history goes up in one batch', async () => {
  await assertSucceeds(setDoc(doc(db('ali'), 'khatas/k'), newKhata('ali')));
  const d = db('ali');
  const batch = writeBatch(d);
  for (let i = 0; i < 400; i++) batch.set(doc(d, `khatas/k/entries/h${i}`), entry('ali'));
  await assertSucceeds(batch.commit());
});

test('outsiders see nothing, and cannot look for khatas or codes', async () => {
  await connected();
  await assertFails(getDoc(doc(db('eve'), 'khatas/k')));
  await assertFails(getDocs(collection(db('eve'), 'khatas/k/entries')));
  await assertFails(setDoc(e('eve', 'x'), entry('eve')));
  await assertFails(getDocs(collection(db('eve'), 'khatas')));
  await assertFails(getDocs(collection(db('eve'), 'invites')));
  await assertFails(getDoc(doc(env.unauthenticatedContext().firestore(), `invites/${CODE}`)));
});

test('a code works once', async () => {
  await connected();
  await assertFails(join('eve'));
});

test('joining needs a real code for this khata that has not expired', async () => {
  await start();
  await assertFails(join('eve', 'ZZZZZZZZZZ'));
  await assertSucceeds(setDoc(doc(db('eve'), 'khatas/other'), newKhata('eve')));
  await assertSucceeds(setDoc(doc(db('eve'), 'invites/EEEEEEEEEE'), invite('eve', { khataId: 'other' })));
  await assertFails(join('eve', 'EEEEEEEEEE'));
  await assertSucceeds(setDoc(doc(db('ali'), 'invites/BBBBBBBBBB'), invite('ali', { expiresAt: Date.now() - 1000 })));
  await assertFails(join('eve', 'BBBBBBBBBB'));
});

test('nobody can make an invite to a khata that is not theirs', async () => {
  await start();
  await assertFails(setDoc(doc(db('eve'), 'invites/EEEEEEEEEE'), invite('eve')));
  await assertFails(setDoc(doc(db('ali'), 'invites/CCCCCCCCCC'), invite('ali', { expiresAt: Date.now() + 30 * DAY })));
});

test('joining cannot add someone else or change the other name', async () => {
  await start();
  const ref = doc(db('eve'), 'khatas/k');
  await assertFails(updateDoc(ref, { members: ['ali', 'mallory'], joinCode: CODE }));
  await assertFails(updateDoc(ref, { members: ['eve', 'ali'], 'names.eve': 'Eve', joinCode: CODE }));
  await assertFails(updateDoc(ref, { members: arrayUnion('eve'), 'names.eve': 'Eve', 'names.ali': 'Fool', joinCode: CODE }));
});

test('only the person who added an entry can change it', async () => {
  await connected();
  await assertSucceeds(setDoc(e('ali', 'a1'), entry('ali', { amount: 700 })));
  await assertFails(updateDoc(e('bilal', 'a1'), { amount: 1 }));
  await assertFails(updateDoc(e('bilal', 'a1'), { deleted: true }));
  await assertFails(deleteDoc(e('bilal', 'a1')));
  await assertFails(deleteDoc(e('ali', 'a1')));
  await assertSucceeds(updateDoc(e('bilal', 'a1'), { disputed: true }));
  await assertSucceeds(setDoc(e('ali', 'a1'), entry('ali', { deleted: true })));
});

test('entries cannot be faked or broken', async () => {
  await connected();
  await assertFails(setDoc(e('bilal', 'f'), entry('ali')));
  await assertFails(setDoc(e('ali', 'a1'), entry('bilal')));
  await assertFails(setDoc(e('bilal', 'f'), entry('bilal', { amount: -5 })));
  await assertFails(setDoc(e('bilal', 'f'), entry('bilal', { amount: 1.5 })));
  await assertFails(setDoc(e('bilal', 'f'), entry('bilal', { reason: 'x'.repeat(201) })));
  await assertFails(setDoc(e('bilal', 'f'), entry('bilal', { extra: 1 })));
});

test('either person can stop sharing, for good', async () => {
  await connected();
  await assertSucceeds(updateDoc(doc(db('bilal'), 'khatas/k'), { closed: true }));
  await assertFails(setDoc(e('ali', 'late'), entry('ali')));
  await assertFails(updateDoc(doc(db('ali'), 'khatas/k'), { closed: false }));
  // The last entries can still be read, to keep a copy.
  await assertSucceeds(getDocs(collection(db('ali'), 'khatas/k/entries')));
});

test('a cancelled invite is removed completely, a joined khata is not', async () => {
  await start();
  await assertFails(deleteDoc(doc(db('eve'), 'khatas/k')));
  await assertSucceeds(deleteDoc(e('ali', 'a1')));
  await assertSucceeds(deleteDoc(doc(db('ali'), 'khatas/k')));
  await assertFails(join('bilal'));
  await env.clearFirestore();
  await connected();
  await assertFails(deleteDoc(doc(db('ali'), 'khatas/k')));
});
