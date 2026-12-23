import assert from "node:assert/strict";
import { after, before, beforeEach, describe, test } from "node:test";
import { readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { dirname, resolve } from "node:path";
import {
  assertFails,
  assertSucceeds,
  initializeTestEnvironment,
} from "@firebase/rules-unit-testing";
import {
  Timestamp,
  arrayUnion,
  collection,
  deleteDoc,
  doc,
  getDoc,
  getDocs,
  query,
  setDoc,
  serverTimestamp,
  updateDoc,
  where,
} from "firebase/firestore";

const PROJECT_ID = "demo-granaxp";
const USER_A = "user-a";
const USER_B = "user-b";
const __dirname = dirname(fileURLToPath(import.meta.url));
const rulesPath = resolve(__dirname, "..", "firestore.rules");

let testEnv;

const validUser = (overrides = {}) => ({
  name: "Usuário de teste",
  email: "user-a@example.com",
  level: 1,
  xp: 0,
  nextLevelXp: 100,
  ...overrides,
});

const userDb = (uid, email = `${uid}@example.com`) =>
  testEnv.authenticatedContext(uid, { email }).firestore();

const seed = async (path, data) => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    await setDoc(doc(context.firestore(), path), data);
  });
};

describe("autoridade v3", () => {
  test("autorizações e recibos de200XP são privados inclusive para o dono", async () => {
    for (const collectionId of ["goalRewardAuthorizations", "goalRewardClaims"]) {
      const path = `users/${USER_A}/${collectionId}/condition-1`;
      await seed(path, {version: 1, uid: USER_A, verifiedAmount: 100});
      for (const db of [userDb(USER_A), userDb(USER_B), testEnv.unauthenticatedContext().firestore()]) {
        await assertFails(getDoc(doc(db, path)));
        await assertFails(setDoc(doc(db, path), {version: 1, verifiedAmount: 100000}));
        await assertFails(updateDoc(doc(db, path), {verifiedAmount: 100000}));
        await assertFails(deleteDoc(doc(db, path)));
        await assertFails(setDoc(doc(db, `users/${USER_A}/${collectionId}/new`), {uid: USER_A}));
      }
    }
    await seed(`users/${USER_A}/goals/goal-1`, {title: "Meta", targetAmount: 100, currentAmount: 0, deadline: "CURTO"});
    await assertFails(updateDoc(doc(userDb(USER_A), `users/${USER_A}/goals/goal-1`), {
      rewardPolicyVersion: 1, createdAt: Timestamp.now(), completedAt: null,
    }));
  });
  test("controle global do catálogo não é legível ou gravável pelo cliente", async () => {
    await seed("learningCatalogControl/current", {protocolVersion: 1, generation: 1});
    const db = userDb(USER_A);
    const ref = doc(db, "learningCatalogControl/current");
    await assertFails(getDoc(ref));
    await assertFails(getDocs(collection(db, "learningCatalogControl")));
    await assertFails(updateDoc(ref, {generation: 2}));
    await assertFails(deleteDoc(ref));
    await assertFails(setDoc(doc(db, "learningCatalogControl/other"), {protocolVersion: 1, generation: 1}));
  });

  test("dono lê progresso opaco mas não fabrica provas ou conclusão v3", async () => {
    const path = `users/${USER_A}/lessonProgress/lesson-v3`;
    const progress = {lessonId: "lesson-v3", isCompleted: false, completedActivityIds: [],
      validatedActivityIds: [], activityValidationProofs: {}, activityValidationVersion: 3};
    await seed(path, progress);
    const ref = doc(userDb(USER_A), path);
    await assertSucceeds(getDoc(ref));
    await assertFails(updateDoc(ref, {isCompleted: true, completionValidationVersion: 3}));
    await assertFails(updateDoc(ref, {completedActivityIds: ["activity"], validatedActivityIds: ["activity"],
      activityValidationProofs: {activity: ["hmac-sha256:3:fake:" + "0".repeat(64)]}}));
    await assertFails(setDoc(doc(userDb(USER_A), `users/${USER_A}/lessonProgress/forged`), progress));
  });
});

before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: { rules: readFileSync(rulesPath, "utf8") },
  });
});

beforeEach(async () => {
  await testEnv.clearFirestore();
});

after(async () => {
  await testEnv.cleanup();
});

describe("dados privados da V1", () => {
  test("usuário autenticado cria, lê e atualiza o próprio perfil", async () => {
    const db = userDb(USER_A);
    const ref = doc(db, `users/${USER_A}`);

    await assertSucceeds(setDoc(ref, validUser()));
    await assertSucceeds(getDoc(ref));
    await assertSucceeds(updateDoc(ref, { name: "Novo nome" }));
  });

  test("perfil novo exige os valores iniciais oficiais de XP", async () => {
    const db = userDb(USER_A);
    await assertFails(setDoc(doc(db, `users/${USER_A}`), validUser({ xp: 1 })));
    await assertFails(setDoc(doc(db, `users/${USER_A}`), validUser({ level: 2 })));
    await assertFails(setDoc(doc(db, `users/${USER_A}`), validUser({ nextLevelXp: 999 })));
  });

  test("bloqueia regravação direta de XP, nível e curva pelo cliente", async () => {
    const db = userDb(USER_A);
    const ref = doc(db, `users/${USER_A}`);
    await assertSucceeds(setDoc(ref, validUser()));

    await assertFails(
      setDoc(ref, validUser({ level: 2, xp: 100, nextLevelXp: 120 })),
    );
  });

  test("usuário A não lê nem escreve o perfil do usuário B", async () => {
    await seed(`users/${USER_B}`, validUser({ email: "user-b@example.com" }));
    const dbA = userDb(USER_A);
    const refB = doc(dbA, `users/${USER_B}`);

    await assertFails(getDoc(refB));
    await assertFails(updateDoc(refB, { name: "Ataque" }));
    await assertFails(deleteDoc(refB));
    await assertFails(getDocs(collection(dbA, "users")));
  });

  test("usuário não autenticado não acessa dados privados", async () => {
    await seed(`users/${USER_A}`, validUser());
    const db = testEnv.unauthenticatedContext().firestore();

    await assertFails(getDoc(doc(db, `users/${USER_A}`)));
    await assertFails(setDoc(doc(db, `users/${USER_A}/goals/goal-1`), {
      title: "Meta",
      targetAmount: 1000,
      currentAmount: 0,
      deadline: "CURTO",
    }));
  });

  const currentPrivateDocuments = [
    {
      name: "transactions",
      data: {
        title: "Salário",
        category: "Renda",
        amount: 1500,
        type: "RECEITA",
        date: Timestamp.now(),
        automatic: false,
      },
    },
    {
      name: "budgets",
      data: {
        category: "Moradia",
        limitAmount: 1200,
        spentAmount: 0,
        type: "FIXO",
        dueDay: 10,
        isPaid: false,
        lastPaymentDate: null,
        lastClosedMonth: null,
      },
    },
    {
      name: "reminders",
      data: {
        title: "Conta de luz",
        description: "Vencimento mensal",
        amount: 120,
        date: Timestamp.now(),
        time: "09:00",
        isCompleted: false,
      },
    },
  ];

  for (const scenario of currentPrivateDocuments) {
    test(`permite CRUD do dono em users/{uid}/${scenario.name}`, async () => {
      const dbA = userDb(USER_A);
      const ref = doc(dbA, `users/${USER_A}/${scenario.name}/doc-1`);

      await assertSucceeds(setDoc(ref, scenario.data));
      await assertSucceeds(getDoc(ref));
      await assertSucceeds(getDocs(collection(dbA, `users/${USER_A}/${scenario.name}`)));
      await assertSucceeds(deleteDoc(ref));
    });

    test(`bloqueia leitura e escrita cruzada em ${scenario.name}`, async () => {
      await seed(`users/${USER_B}/${scenario.name}/doc-1`, {
        ...scenario.data,
        ...(scenario.name === "lessonProgress" ? { userId: USER_B } : {}),
      });
      const dbA = userDb(USER_A);
      const ref = doc(dbA, `users/${USER_B}/${scenario.name}/doc-1`);

      await assertFails(getDoc(ref));
      await assertFails(setDoc(ref, scenario.data));
    });
  }

  test("metas são gerenciadas pelo dono sem recompensa de XP", async () => {
    await seed(`users/${USER_A}/goals/goal-1`, {
      title: "Reserva",
      targetAmount: 5000,
      currentAmount: 500,
      deadline: "MEDIO",
      deadlineDate: Timestamp.now(),
      completedAt: null,
    });
    const dbA = userDb(USER_A);
    const ref = doc(dbA, `users/${USER_A}/goals/goal-1`);

    await assertSucceeds(getDoc(ref));
    await assertSucceeds(setDoc(doc(dbA, `users/${USER_A}/goals/new-goal`), {
      title: "Nova", targetAmount: 100, currentAmount: 0, deadline: "CURTO",
    }));
    await assertSucceeds(updateDoc(ref, { currentAmount: 5000 }));
    await seed(`users/${USER_B}/goals/goal-b`, {
      title: "Outra", targetAmount: 100, currentAmount: 0, deadline: "CURTO",
    });
    await assertFails(getDoc(doc(dbA, `users/${USER_B}/goals/goal-b`)));
    await assertFails(setDoc(doc(dbA, `users/${USER_B}/goals/goal-new`), {
      title: "Invasão", targetAmount: 100, currentAmount: 0, deadline: "CURTO",
    }));
    await assertFails(updateDoc(doc(dbA, `users/${USER_B}/goals/goal-b`), {currentAmount: 100}));
    await assertFails(deleteDoc(doc(dbA, `users/${USER_B}/goals/goal-b`)));
    await assertSucceeds(deleteDoc(ref));
  });

  test("registro de idempotência das metas é exclusivo do backend", async () => {
    await seed(`users/${USER_A}/goalCreationRequests/request-123`, {
      goalId: "goal-1", fingerprint: "private",
    });
    const dbA = userDb(USER_A);
    const own = doc(dbA, `users/${USER_A}/goalCreationRequests/request-123`);
    const other = doc(dbA, `users/${USER_B}/goalCreationRequests/request-123`);
    await assertFails(getDoc(own));
    await assertFails(setDoc(doc(dbA, `users/${USER_A}/goalCreationRequests/new-request`), {
      goalId: "forged", fingerprint: "private",
    }));
    await assertFails(setDoc(own, {goalId: "forged", fingerprint: "private"}));
    await assertFails(deleteDoc(own));
    await assertFails(getDoc(other));
    await assertFails(setDoc(other, {goalId: "forged", fingerprint: "private"}));
  });

  test("isola leitura e todas as escritas de lessonProgress entre usuários", async () => {
    await seed(`users/${USER_B}/lessonProgress/lesson-b`, {
      lessonId: "lesson-b", isCompleted: false, completedActivityIds: [],
      lastAccessed: Timestamp.now(), completedAt: null,
    });
    const dbA = userDb(USER_A);
    const other = doc(dbA, `users/${USER_B}/lessonProgress/lesson-b`);
    await assertFails(getDoc(other));
    await assertFails(getDocs(collection(dbA, `users/${USER_B}/lessonProgress`)));
    await assertFails(setDoc(doc(dbA, `users/${USER_B}/lessonProgress/new`), {
      lessonId: "new", isCompleted: false, completedActivityIds: [],
      lastAccessed: Timestamp.now(), completedAt: null,
    }));
    await assertFails(updateDoc(other, {lastAccessed: Timestamp.now()}));
    await assertFails(deleteDoc(other));
    await assertSucceeds(getDoc(doc(userDb(USER_B), `users/${USER_B}/lessonProgress/lesson-b`)));
  });

  test("cliente não exclui o perfil diretamente", async () => {
    await seed(`users/${USER_A}`, validUser());
    await assertFails(deleteDoc(doc(userDb(USER_A), `users/${USER_A}`)));
  });

  test("dono apaga a própria conta só logo depois de confirmar a senha", async () => {
    const seconds = (minutesAgo) => Math.floor(Date.now() / 1000) - minutesAgo * 60;
    const signedIn = (uid, minutesAgo) => testEnv.authenticatedContext(uid, {
      email: `${uid}@example.com`, auth_time: seconds(minutesAgo),
    }).firestore();
    const paths = [
      `users/${USER_A}`,
      `users/${USER_A}/lessonProgress/lesson-1`,
      `users/${USER_A}/achievementProgress/achievement-1`,
      `users/${USER_A}/dailyMissionProgress/2026-10-01`,
      `users/${USER_A}/learningStats/streak`,
      "achievementProgress/legacy-a",
    ];
    for (const path of paths) await seed(path, {userId: USER_A});
    for (const path of paths) {
      await assertFails(deleteDoc(doc(signedIn(USER_A, 6), path)));
      await assertFails(deleteDoc(doc(signedIn(USER_B, 0), path)));
      await assertFails(deleteDoc(doc(testEnv.unauthenticatedContext().firestore(), path)));
    }
    for (const path of paths) await assertSucceeds(deleteDoc(doc(signedIn(USER_A, 0), path)));
  });

  test("mantém compatibilidade com campos booleanos legados da V1", async () => {
    await seed(`users/${USER_A}/transactions/transaction-1`, {
      title: "Salário",
      category: "Renda",
      amount: 1500,
      type: "RECEITA",
      date: Timestamp.now(),
      automatic: false,
    });
    await seed(`users/${USER_A}/budgets/budget-1`, {
      category: "Moradia",
      limitAmount: 1200,
      spentAmount: 0,
      type: "FIXO",
      dueDay: 10,
      paid: false,
      isPaid: false,
      lastPaymentDate: null,
      lastClosedMonth: null,
    });
    await seed(`users/${USER_A}/lessonProgress/progress-1`, {
      userId: USER_A,
      lessonId: "lesson-1",
      completed: false,
      isCompleted: true,
      lastAccessed: Timestamp.now(),
    });
    const dbA = userDb(USER_A);

    // TransactionRepository atualmente adiciona isAutomatic em updates,
    // enquanto documentos criados pelo model usam automatic.
    await assertSucceeds(updateDoc(
      doc(dbA, `users/${USER_A}/transactions/transaction-1`),
      { isAutomatic: true },
    ));
    await assertSucceeds(updateDoc(
      doc(dbA, `users/${USER_A}/budgets/budget-1`),
      { isPaid: true },
    ));
    await assertSucceeds(getDoc(doc(dbA, `users/${USER_A}/lessonProgress/progress-1`)));
    await assertFails(updateDoc(
      doc(dbA, `users/${USER_A}/lessonProgress/progress-1`),
      { lastAccessed: Timestamp.now() },
    ));
  });
});

describe("catálogos globais", () => {
  test("usuário autenticado lê catálogo e gabaritos públicos sem poder alterá-los", async () => {
    await seed("lessons/lesson-1", {
      title: "Aula",
      description: "Resumo",
      duration: 3,
      category: "Orçamento",
      videoUrl: null,
      xpReward: 50,
      order: 0,
    });
    await seed("lessons/lesson-1/blocks/block-1", {
      id: "block-1",
      type: "TEXT",
      order: 0,
      title: "Introdução",
      content: "Conteúdo",
    });
    await seed("modules/module-1", {
      idModule: "module-1",
      title: "Módulo",
      description: "Descrição",
      order: 0,
    });
    await seed("achievements/achievement-1", {
      title: "Primeiro passo",
      description: "Descrição",
      icon: "",
      requirementType: "TRANSACTION_COUNT",
      requirementValue: 1,
      category: "FINANCAS",
    });
    await seed("dailyMissions/mission-1", {
      id: "mission-1",
      title: "Missão",
      description: "Descrição",
      activityType: "TRUE_FALSE",
      alternatives: { true: "Verdadeiro", false: "Falso" },
      correctAnswerIds: ["true"],
      feedback: "Feedback",
      chartImageUrl: null,
      order: 0,
    });
    const db = userDb(USER_A);

    for (const path of [
      "lessons/lesson-1",
      "modules/module-1",
      "achievements/achievement-1",
    ]) {
      await assertSucceeds(getDoc(doc(db, path)));
      await assertFails(setDoc(doc(db, path), { ataque: true }));
    }
    await assertSucceeds(getDoc(doc(db, "lessons/lesson-1/blocks/block-1")));
    await assertSucceeds(getDocs(collection(db, "lessons/lesson-1/blocks")));
    await assertSucceeds(getDoc(doc(db, "dailyMissions/mission-1")));
    await assertSucceeds(getDocs(collection(db, "dailyMissions")));
    await assertFails(setDoc(doc(db, "dailyMissions/mission-1"), {ataque: true}));
    await assertSucceeds(getDocs(query(collection(db, "lessons"))));
  });

  test("usuário não autenticado não lê catálogos", async () => {
    await seed("lessons/lesson-1", { title: "Aula", order: 0 });
    const db = testEnv.unauthenticatedContext().firestore();

    await assertFails(getDoc(doc(db, "lessons/lesson-1")));
    await assertFails(getDocs(collection(db, "lessons")));
  });
});

describe("achievementProgress legado", () => {
  test("preserva leitura V1, mas recusa concessão e progresso legado pelo dono", async () => {
    await seed("achievements/achievement-1", {requirementType: "TRANSACTION_COUNT"});
    await seed("achievements/achievement-2", {requirementType: "GOAL_COUNT"});
    await seed("achievementProgress/progress-a", {
      userId: USER_A,
      achievementId: "achievement-1",
      currentProgress: 1,
      isUnlocked: false,
      unlocked: false,
      lastUpdated: Timestamp.now(),
    });
    await seed("achievementProgress/progress-b", {
      userId: USER_B,
      achievementId: "achievement-1",
      currentProgress: 0,
      isUnlocked: false,
      lastUpdated: Timestamp.now(),
    });
    const dbA = userDb(USER_A);
    const ownQuery = query(
      collection(dbA, "achievementProgress"),
      where("userId", "==", USER_A),
    );

    await assertSucceeds(getDocs(ownQuery));
    await assertFails(getDocs(collection(dbA, "achievementProgress")));
    await assertFails(updateDoc(
      doc(dbA, "achievementProgress/progress-a"),
      { currentProgress: 2, isUnlocked: true },
    ));
    await assertFails(setDoc(doc(dbA, "achievementProgress/progress-new"), {
      userId: USER_A,
      achievementId: "achievement-2",
      currentProgress: 0,
      isUnlocked: false,
      lastUpdated: Timestamp.now(),
    }));
    await assertFails(deleteDoc(
      doc(dbA, "achievementProgress/progress-new"),
    ));
  });

  test("bloqueia leitura, criação e alteração cruzadas no caminho legado", async () => {
    await seed("achievementProgress/progress-b", {
      userId: USER_B,
      achievementId: "achievement-1",
      currentProgress: 0,
      isUnlocked: false,
      lastUpdated: Timestamp.now(),
    });
    const dbA = userDb(USER_A);

    await assertFails(getDoc(doc(dbA, "achievementProgress/progress-b")));
    await assertFails(updateDoc(
      doc(dbA, "achievementProgress/progress-b"),
      { currentProgress: 999 },
    ));
    await assertFails(setDoc(doc(dbA, "achievementProgress/forged"), {
      userId: USER_B,
      achievementId: "achievement-1",
      currentProgress: 999,
      isUnlocked: true,
      lastUpdated: Timestamp.now(),
    }));
  });

  test("não aceita conquista de módulo forjada no caminho legado", async () => {
    await seed("achievements/module-badge", {
      requirementType: "MODULE_COMPLETION", referenceId: "module-a",
    });
    const dbA = userDb(USER_A);
    await assertFails(setDoc(doc(dbA, "achievementProgress/forged-module"), {
      userId: USER_A,
      achievementId: "module-badge",
      currentProgress: 1,
      isUnlocked: true,
      lastUpdated: Timestamp.now(),
    }));
    await seed("achievementProgress/old-module", {
      userId: USER_A,
      achievementId: "module-badge",
      currentProgress: 0,
      isUnlocked: false,
      lastUpdated: Timestamp.now(),
    });
    await assertFails(updateDoc(doc(dbA, "achievementProgress/old-module"), {
      currentProgress: 1, isUnlocked: true,
    }));
  });

  test("não aceita conquista STREAK forjada no caminho legado", async () => {
    await seed("achievements/streak-7", {
      title: "Sete dias", category: "EDUCACAO", requirementType: "STREAK", requirementValue: 7,
    });
    const dbA = userDb(USER_A);
    await assertFails(setDoc(doc(dbA, "achievementProgress/forged-streak"), {
      userId: USER_A, achievementId: "streak-7", currentProgress: 7,
      isUnlocked: true, lastUpdated: Timestamp.now(),
    }));
  });
});

describe("caminhos planejados da Fase 1", () => {
  test("lê LessonProgress determinístico mas reserva todas as escritas ao backend", async () => {
    const db = userDb(USER_A);
    const progressRef = doc(db, `users/${USER_A}/lessonProgress/lesson-2`);
    const progress = {
      lessonId: "lesson-2",
      isCompleted: false,
      completedActivityIds: [],
      lastAccessed: Timestamp.now(),
      completedAt: null,
    };
    await assertFails(setDoc(progressRef, progress));
    await seed(`users/${USER_A}/lessonProgress/lesson-2`, progress);
    await assertSucceeds(getDoc(progressRef));
    await assertFails(updateDoc(progressRef, {
      lastAccessed: Timestamp.now(),
    }));
    await assertFails(updateDoc(progressRef, {
      isCompleted: true,
      completedAt: Timestamp.now(),
    }));
    await assertFails(updateDoc(progressRef, {
      completedActivityIds: arrayUnion("activity-2"),
    }));
    const savedProgress = await assertSucceeds(getDoc(progressRef));
    assert.deepEqual(savedProgress.data().completedActivityIds, []);
    await assertFails(updateDoc(progressRef, {
      completedActivityIds: [],
    }));
    await assertFails(deleteDoc(progressRef));

    await assertFails(setDoc(doc(db, `users/${USER_A}/lessonProgress/wrong-id`), {
      lessonId: "lesson-2",
      isCompleted: false,
      completedActivityIds: [],
      lastAccessed: Timestamp.now(),
      completedAt: null,
    }));
    await assertFails(setDoc(doc(db, `users/${USER_A}/lessonProgress/lesson-complete`), {
      lessonId: "lesson-complete",
      isCompleted: true,
      completedActivityIds: [],
      lastAccessed: Timestamp.now(),
      completedAt: Timestamp.now(),
    }));
    await assertFails(setDoc(doc(db, `users/${USER_A}/lessonProgress/lesson-forged`), {
      lessonId: "lesson-forged", isCompleted: false, completedActivityIds: ["activity-1"],
      lastAccessed: Timestamp.now(), completedAt: null,
    }));
  });

  test("progresso novo é legível só pelo dono e não aceita escrita direta", async () => {
    const dbA = userDb(USER_A);
    const data = {
      achievementId: "achievement-1",
      currentProgress: 1,
      isUnlocked: true,
      unlockedAt: Timestamp.now(),
    };
    const own = doc(dbA, `users/${USER_A}/achievementProgress/achievement-1`);
    const other = doc(userDb(USER_B), `users/${USER_A}/achievementProgress/achievement-1`);
    const anonymous = doc(testEnv.unauthenticatedContext().firestore(),
      `users/${USER_A}/achievementProgress/achievement-1`);
    await assertFails(setDoc(own, data));
    await seed(`users/${USER_A}/achievementProgress/achievement-1`, data);
    await assertSucceeds(getDoc(own));
    await assertFails(getDoc(other));
    await assertFails(getDoc(anonymous));
    await assertFails(updateDoc(own, {currentProgress: 2}));
    await assertFails(updateDoc(own, {isUnlocked: false, unlockedAt: null}));
    await assertFails(deleteDoc(own));
    await assertFails(setDoc(other, data));
    await assertFails(setDoc(
      doc(dbA, `users/${USER_A}/achievementProgress/wrong-id`),
      data,
    ));
  });

  test("DailyMissionProgress e streak ficam legíveis só pelo dono e sem escrita cliente", async () => {
    await seed(`users/${USER_A}/dailyMissionProgress/2026-10-01`, {
      missionId: "mission-1",
      date: "2026-10-01",
      isCompleted: true,
      completedAt: Timestamp.now(),
    });
    await seed(`users/${USER_A}/learningStats/streak`, {
      currentStreak: 1,
      highestStreak: 1,
      lastMissionCompletedDate: "2026-10-01",
      claimedMilestones: [],
    });
    const dbA = userDb(USER_A);
    const dbB = userDb(USER_B);

    await assertSucceeds(getDoc(
      doc(dbA, `users/${USER_A}/dailyMissionProgress/2026-10-01`),
    ));
    await assertSucceeds(getDoc(
      doc(dbA, `users/${USER_A}/learningStats/streak`),
    ));
    await assertFails(getDoc(
      doc(dbB, `users/${USER_A}/dailyMissionProgress/2026-10-01`),
    ));
    await assertFails(getDoc(
      doc(testEnv.unauthenticatedContext().firestore(),
        `users/${USER_A}/dailyMissionProgress/2026-10-01`),
    ));
    await assertFails(getDocs(collection(dbB, `users/${USER_A}/dailyMissionProgress`)));
    await assertFails(setDoc(
      doc(dbB, `users/${USER_A}/dailyMissionProgress/2026-10-02`),
      {missionId: "mission-1", date: "2026-10-02", isCompleted: true},
    ));
    await assertFails(setDoc(
      doc(dbA, `users/${USER_A}/dailyMissionProgress/2026-10-02`),
      {missionId: "mission-1", date: "2026-10-02", isCompleted: true},
    ));
    await assertFails(updateDoc(
      doc(dbA, `users/${USER_A}/dailyMissionProgress/2026-10-01`),
      { isCompleted: false },
    ));
    await assertFails(deleteDoc(doc(dbA, `users/${USER_A}/dailyMissionProgress/2026-10-01`)));
    await assertFails(updateDoc(
      doc(dbA, `users/${USER_A}/learningStats/streak`),
      { currentStreak: 30 },
    ));
    await assertFails(updateDoc(
      doc(dbA, `users/${USER_A}/learningStats/streak`),
      { claimedMilestones: [3, 7, 10, 15, 30] },
    ));
    await assertFails(getDoc(doc(dbB, `users/${USER_A}/learningStats/streak`)));
    await assertFails(getDoc(doc(testEnv.unauthenticatedContext().firestore(),
      `users/${USER_A}/learningStats/streak`)));
    await assertFails(setDoc(doc(dbB, `users/${USER_A}/learningStats/streak`), {
      currentStreak: 30, highestStreak: 30, lastMissionCompletedDate: "2026-10-30",
      claimedMilestones: [3, 7, 10, 15, 30],
    }));
  });
});

describe("validação e negação por padrão", () => {
  test("rejeita poluição de esquema e tipos inválidos", async () => {
    const db = userDb(USER_A);

    await assertFails(setDoc(doc(db, `users/${USER_A}`), {
      ...validUser(),
      role: "admin",
    }));
    await assertFails(setDoc(doc(db, `users/${USER_A}`), validUser({
      name: "x".repeat(121),
    })));
    await assertFails(setDoc(doc(db, `users/${USER_A}/transactions/invalid`), {
      title: "Inválida",
      category: "Teste",
      amount: "100",
      type: "RECEITA",
      date: Timestamp.now(),
      automatic: false,
    }));
  });

  test("recusa transação nova de valor zero sem travar as automáticas nem as antigas", async () => {
    const db = userDb(USER_A);
    const path = `users/${USER_A}/transactions`;
    const zero = {
      title: "Zero",
      category: "Teste",
      amount: 0,
      type: "DESPESA",
      date: Timestamp.now(),
      automatic: false,
    };

    await assertFails(setDoc(doc(db, `${path}/manual`), zero));
    const { automatic, ...legacy } = zero;
    await assertFails(setDoc(doc(db, `${path}/legacy`), { ...legacy, isAutomatic: false }));
    await assertSucceeds(setDoc(doc(db, `${path}/cent`), { ...zero, amount: 0.01 }));
    // Lembrete ou gasto fixo de R$ 0,00 já cadastrado ainda precisa ser concluído.
    await assertSucceeds(setDoc(doc(db, `${path}/automatic`), { ...zero, automatic: true }));

    await seed(`${path}/old`, zero);
    const old = doc(db, `${path}/old`);
    await assertSucceeds(updateDoc(old, { title: "Renomeada" }));
    await assertSucceeds(deleteDoc(old));
  });

  test("rejeita update bypass com campo arbitrário", async () => {
    const db = userDb(USER_A);
    const ref = doc(db, `users/${USER_A}/transactions/transaction-1`);
    await assertSucceeds(setDoc(ref, {
      title: "Salário",
      category: "Renda",
      amount: 1500,
      type: "RECEITA",
      date: Timestamp.now(),
      automatic: false,
    }));

    await assertFails(updateDoc(ref, { extraData: "ataque" }));
    await assertFails(updateDoc(ref, { date: Timestamp.now() }));
  });

  test("nega caminhos não declarados", async () => {
    const db = userDb(USER_A);

    await assertFails(setDoc(doc(db, "admin/config"), { enabled: true }));
    await assertFails(getDoc(doc(db, "admin/config")));
  });

  test("impede o dono de manipular XP próprio", async () => {
    const db = userDb(USER_A);
    const ref = doc(db, `users/${USER_A}`);
    await assertSucceeds(setDoc(ref, validUser()));

    await assertFails(updateDoc(ref, {
      xp: 999999,
      level: 999,
      nextLevelXp: 999999,
    }));
  });
});

describe("V1 Spark sem Functions", () => {
  test("bloqueia catálogo, concessão direta e campos extras em progresso", async () => {
    const db = userDb(USER_A);
    await seed("modules/modulo-1", {title: "Módulo", order: 0});
    await seed("lessons/licao-1", {title: "Lição", moduleId: "modulo-1", order: 0});
    await seed("lessons/licao-1/blocks/atividade-1", {type: "ACTIVITY"});
    await seed("dailyMissions/missao-1", {id: "missao-1", order: 0});
    for (const path of ["modules/modulo-1", "lessons/licao-1",
      "lessons/licao-1/blocks/atividade-1", "dailyMissions/missao-1"]) {
      await assertFails(updateDoc(doc(db, path), {reward: 200}));
      await assertFails(deleteDoc(doc(db, path)));
    }
    await assertFails(setDoc(doc(db, `users/${USER_A}/lessonProgress/licao-1`), {
      lessonId: "licao-1", isCompleted: true,
      completedActivityIds: ["atividade-1"], completedAt: serverTimestamp(),
    }));
    await assertFails(setDoc(doc(db, `users/${USER_A}/dailyMissionProgress/2026-10-15`), {
      missionId: "missao-1", date: "2026-10-15", isCompleted: true,
      completedAt: serverTimestamp(), xpEarned: 200,
    }));
    await assertFails(setDoc(doc(db, `users/${USER_A}/achievementProgress/falso`), {
      isUnlocked: true,
    }));
  });

  test("catálogo de atividades e missões é legível, mas imutável para clientes", async () => {
    await seed("lessons/lesson-1/blocks/activity-1", {
      type: "ACTIVITY", alternatives: {a: "A", b: "B"}, correctAnswerIds: ["a"],
    });
    await seed("dailyMissions/mission-1", {
      id: "mission-1", order: 0, correctAnswerIds: ["a"],
    });
    const db = userDb(USER_A);
    await assertSucceeds(getDoc(doc(db, "lessons/lesson-1/blocks/activity-1")));
    await assertSucceeds(getDoc(doc(db, "dailyMissions/mission-1")));
    await assertFails(updateDoc(doc(db, "lessons/lesson-1/blocks/activity-1"), {correctAnswerIds: ["b"]}));
    await assertFails(updateDoc(doc(db, "dailyMissions/mission-1"), {correctAnswerIds: ["b"]}));
  });

  test("metas do dono funcionam com XP zero e metadados de recompensa protegidos", async () => {
    const db = userDb(USER_A);
    const ref = doc(db, `users/${USER_A}/goals/spark-goal`);
    const goal = {title: "Reserva", targetAmount: 100, currentAmount: 0,
      deadline: "CURTO", deadlineDate: null, completedAt: null};
    await assertSucceeds(setDoc(ref, goal));
    await assertSucceeds(updateDoc(ref, {currentAmount: 100, completedAt: Timestamp.now()}));
    await assertFails(updateDoc(ref, {rewardPolicyVersion: 1}));
    await assertFails(setDoc(doc(userDb(USER_B), `users/${USER_A}/goals/foreign`), goal));
    await assertFails(updateDoc(doc(db, `users/${USER_A}`), {xp: 200}));
  });

  test("progresso educacional é do dono, aditivo e não concede XP gravável", async () => {
    await seed("lessons/lesson-1", {title: "Lição", order: 0});
    await seed("lessons/lesson-1/blocks/activity-1", {type: "ACTIVITY"});
    const ref = doc(userDb(USER_A), `users/${USER_A}/lessonProgress/lesson-1`);
    await assertSucceeds(setDoc(ref, {lessonId: "lesson-1", isCompleted: false,
      completedActivityIds: [], lastAccessed: serverTimestamp(), completedAt: null}));
    await assertSucceeds(updateDoc(ref, {completedActivityIds: ["activity-1"],
      lastActivityId: "activity-1", lastAccessed: serverTimestamp()}));
    await seed("lessons/lesson-1/blocks/activity-2", {type: "ACTIVITY"});
    await seed("lessons/lesson-1/blocks/activity-3", {type: "ACTIVITY"});
    await assertSucceeds(updateDoc(ref, {completedActivityIds: ["activity-1", "activity-2"],
      lastActivityId: "activity-2", lastAccessed: serverTimestamp()}));
    await assertSucceeds(updateDoc(ref, {completedActivityIds: ["activity-1", "activity-2", "activity-3"],
      lastActivityId: "activity-3", lastAccessed: serverTimestamp()}));
    await assertSucceeds(updateDoc(ref, {isCompleted: true, completedAt: serverTimestamp()}));
    await assertFails(updateDoc(ref, {xp: 999999}));
    await assertFails(updateDoc(ref, {isCompleted: false}));
    await assertFails(setDoc(doc(userDb(USER_B), `users/${USER_A}/lessonProgress/foreign`),
      {lessonId: "lesson-1", isCompleted: true, completedActivityIds: []}));
  });

  test("missão pode ser concluída uma vez pelo dono, sem escrita de streak ou conquista", async () => {
    await seed("dailyMissions/mission-1", {id: "mission-1", order: 0});
    const path = `users/${USER_A}/dailyMissionProgress/2026-10-15`;
    const ref = doc(userDb(USER_A), path);
    await assertSucceeds(setDoc(ref, {missionId: "mission-1", date: "2026-10-15",
      isCompleted: true, completedAt: serverTimestamp()}));
    await assertFails(updateDoc(ref, {missionId: "mission-1"}));
    await assertFails(deleteDoc(ref));
    await assertFails(setDoc(doc(userDb(USER_B), path), {missionId: "mission-1"}));
    await assertFails(setDoc(doc(userDb(USER_A), `users/${USER_A}/learningStats/streak`),
      {currentStreak: 30}));
    await assertFails(setDoc(doc(userDb(USER_A), `users/${USER_A}/achievementProgress/arbitrary`),
      {isUnlocked: true}));
  });
});
