import {
  createRootRoute,
  createRoute,
  createRouter,
  Outlet
} from "@tanstack/react-router";
import { Layout } from "../components/Layout";
import { OverviewPage } from "../features/OverviewPage";
import { AgentsPage } from "../features/AgentsPage";
import { DatasetsPage } from "../features/DatasetsPage";
import { RunsPage } from "../features/RunsPage";
import { ViolationsPage } from "../features/ViolationsPage";
import { BenchmarksPage } from "../features/BenchmarksPage";
import { ConversationVerifierPage } from "../features/ConversationVerifierPage";

const rootRoute = createRootRoute({
  component: () => (
    <Layout>
      <Outlet />
    </Layout>
  )
});

const overviewRoute = createRoute({
  getParentRoute: () => rootRoute,
  path: "/",
  component: OverviewPage
});

const agentsRoute = createRoute({
  getParentRoute: () => rootRoute,
  path: "/agents",
  component: AgentsPage
});

const datasetsRoute = createRoute({
  getParentRoute: () => rootRoute,
  path: "/datasets",
  component: DatasetsPage
});

const runsRoute = createRoute({
  getParentRoute: () => rootRoute,
  path: "/runs",
  component: RunsPage
});

const violationsRoute = createRoute({
  getParentRoute: () => rootRoute,
  path: "/violations",
  component: ViolationsPage
});

const benchmarksRoute = createRoute({
  getParentRoute: () => rootRoute,
  path: "/benchmarks",
  component: BenchmarksPage
});

const verifyRoute = createRoute({
  getParentRoute: () => rootRoute,
  path: "/verify",
  component: ConversationVerifierPage
});

const routeTree = rootRoute.addChildren([
  overviewRoute,
  agentsRoute,
  datasetsRoute,
  runsRoute,
  violationsRoute,
  benchmarksRoute,
  verifyRoute
]);

export const router = createRouter({ routeTree });

declare module "@tanstack/react-router" {
  interface Register {
    router: typeof router;
  }
}
