import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useRef,
  useState,
  type ReactNode,
} from 'react';
import { projectApi, teamApi } from '../api/endpoints';
import { useAuth } from './AuthContext';
import type {
  CreateProjectRequest,
  Project,
  Team,
} from '../types/api';

const TEAM_STORAGE_KEY = 'ao_team_id';
const PROJECT_STORAGE_KEY = 'ao_project_id';

export type WorkspaceModalMode = 'team' | 'project' | 'join' | null;

interface WorkspaceContextValue {
  teams: Team[];
  loadingTeams: boolean;
  selectedTeamId: string | null;
  selectedProjectId: string | null;
  selectedTeam: Team | null;
  selectedProject: Project | null;
  loadingProject: boolean;
  searchQuery: string;
  setSearchQuery: (q: string) => void;
  modalMode: WorkspaceModalMode;
  openModal: (mode: Exclude<WorkspaceModalMode, null>) => void;
  closeModal: () => void;
  refreshTeams: (preferredTeamId?: string, preferredProjectId?: string) => Promise<void>;
  refreshProject: () => Promise<void>;
  updateSelectedProject: (project: Project) => void;
  selectTeam: (teamId: string) => void;
  selectProject: (projectId: string) => void;
  createTeam: (name: string) => Promise<Team>;
  createProject: (teamId: string, data: CreateProjectRequest) => Promise<Project>;
  acceptInvitation: (code: string) => Promise<void>;
}

const WorkspaceContext = createContext<WorkspaceContextValue | null>(null);

function readStorage(key: string): string | null {
  try {
    return window.localStorage.getItem(key);
  } catch {
    return null;
  }
}

function writeStorage(key: string, value: string | null): void {
  try {
    if (value) {
      window.localStorage.setItem(key, value);
    } else {
      window.localStorage.removeItem(key);
    }
  } catch {
    // ignore storage errors
  }
}

export function WorkspaceProvider({ children }: { children: ReactNode }) {
  const { user, loading: authLoading } = useAuth();
  const [teams, setTeams] = useState<Team[]>([]);
  const [loadingTeams, setLoadingTeams] = useState(false);
  const [selectedTeamId, setSelectedTeamId] = useState<string | null>(() => readStorage(TEAM_STORAGE_KEY));
  const [selectedProjectId, setSelectedProjectId] = useState<string | null>(() => readStorage(PROJECT_STORAGE_KEY));
  const [selectedProject, setSelectedProject] = useState<Project | null>(null);
  const [loadingProject, setLoadingProject] = useState(false);
  const [searchQuery, setSearchQuery] = useState('');
  const [modalMode, setModalMode] = useState<WorkspaceModalMode>(null);

  const reconcileSelection = useCallback(
    (loadedTeams: Team[], preferredTeamId?: string, preferredProjectId?: string) => {
      if (loadedTeams.length === 0) {
        setSelectedTeamId(null);
        setSelectedProjectId(null);
        setSelectedProject(null);
        writeStorage(TEAM_STORAGE_KEY, null);
        writeStorage(PROJECT_STORAGE_KEY, null);
        return;
      }

      const candidateTeamId = preferredTeamId ?? readStorage(TEAM_STORAGE_KEY);
      const nextTeam = loadedTeams.find((t) => t.id === candidateTeamId) ?? loadedTeams[0];
      setSelectedTeamId(nextTeam.id);
      writeStorage(TEAM_STORAGE_KEY, nextTeam.id);

      const candidateProjectId = preferredProjectId ?? readStorage(PROJECT_STORAGE_KEY);
      const nextProject =
        nextTeam.projects.find((p) => p.id === candidateProjectId) ?? nextTeam.projects[0] ?? null;
      const nextProjectId = nextProject?.id ?? null;
      setSelectedProjectId(nextProjectId);
      writeStorage(PROJECT_STORAGE_KEY, nextProjectId);
      if (!nextProjectId) {
        setSelectedProject(null);
      }
    },
    []
  );

  const refreshReqIdRef = useRef(0);

  const refreshTeams = useCallback(
    async (preferredTeamId?: string, preferredProjectId?: string) => {
      const reqId = ++refreshReqIdRef.current;
      if (!user) {
        setTeams([]);
        setSelectedTeamId(null);
        setSelectedProjectId(null);
        setSelectedProject(null);
        setLoadingTeams(false);
        return;
      }
      setLoadingTeams(true);
      try {
        const list = await teamApi.listTeams();
        if (reqId !== refreshReqIdRef.current) return;
        setTeams(list);
        reconcileSelection(list, preferredTeamId, preferredProjectId);
      } finally {
        if (reqId === refreshReqIdRef.current) {
          setLoadingTeams(false);
        }
      }
    },
    [user, reconcileSelection]
  );

  useEffect(() => {
    if (authLoading) {
      return;
    }
    if (!user) {
      setTeams([]);
      setSelectedTeamId(null);
      setSelectedProjectId(null);
      setSelectedProject(null);
      setSearchQuery('');
      writeStorage(TEAM_STORAGE_KEY, null);
      writeStorage(PROJECT_STORAGE_KEY, null);
      return;
    }
    void refreshTeams().catch(() => {
      // handled gracefully by empty state
    });
  }, [authLoading, user, refreshTeams]);

  useEffect(() => {
    if (!user || !selectedProjectId) {
      setSelectedProject(null);
      return;
    }
    let active = true;
    setLoadingProject(true);
    projectApi
      .getProject(selectedProjectId)
      .then((proj) => {
        if (active) {
          setSelectedProject(proj);
        }
      })
      .catch(() => {
        if (active) {
          setSelectedProject(null);
        }
      })
      .finally(() => {
        if (active) {
          setLoadingProject(false);
        }
      });
    return () => {
      active = false;
    };
  }, [user, selectedProjectId]);

  const refreshProject = useCallback(async () => {
    if (!user || !selectedProjectId) return;
    setLoadingProject(true);
    try {
      const proj = await projectApi.getProject(selectedProjectId);
      setSelectedProject(proj);
    } finally {
      setLoadingProject(false);
    }
  }, [user, selectedProjectId]);

  const updateSelectedProject = useCallback((project: Project) => {
    setSelectedProject(project);
    setTeams((prev) =>
      prev.map((team) => ({
        ...team,
        projects: team.projects.map((p) =>
          p.id === project.id
            ? {
                ...p,
                name: project.name,
                methodology: project.methodology,
                approvalMode: project.approvalMode,
                wipInProgressLimit: project.wipInProgressLimit,
                wipReviewLimit: project.wipReviewLimit,
                simpleUseInReview: project.simpleUseInReview,
              }
            : p
        ),
      }))
    );
  }, []);

  const selectTeam = useCallback(
    (teamId: string) => {
      const team = teams.find((t) => t.id === teamId);
      if (!team) return;
      setSelectedTeamId(team.id);
      writeStorage(TEAM_STORAGE_KEY, team.id);
      const firstProjectId = team.projects[0]?.id ?? null;
      setSelectedProjectId(firstProjectId);
      writeStorage(PROJECT_STORAGE_KEY, firstProjectId);
      if (!firstProjectId) {
        setSelectedProject(null);
      }
    },
    [teams]
  );

  const selectProject = useCallback(
    (projectId: string) => {
      const ownerTeam = teams.find((t) => t.projects.some((p) => p.id === projectId));
      if (ownerTeam) {
        setSelectedTeamId(ownerTeam.id);
        writeStorage(TEAM_STORAGE_KEY, ownerTeam.id);
      }
      setSelectedProjectId(projectId);
      writeStorage(PROJECT_STORAGE_KEY, projectId);
    },
    [teams]
  );

  const createTeam = useCallback(
    async (name: string): Promise<Team> => {
      const created = await teamApi.createTeam({ name });
      await refreshTeams(created.id);
      return created;
    },
    [refreshTeams]
  );

  const createProject = useCallback(
    async (teamId: string, data: CreateProjectRequest): Promise<Project> => {
      const created = await projectApi.createProject(teamId, data);
      await refreshTeams(teamId, created.id);
      setSelectedProject(created);
      return created;
    },
    [refreshTeams]
  );

  const acceptInvitation = useCallback(
    async (code: string): Promise<void> => {
      await teamApi.acceptInvitation({ code: code.trim() });
      await refreshTeams();
    },
    [refreshTeams]
  );

  const selectedTeam = useMemo(
    () => teams.find((t) => t.id === selectedTeamId) ?? null,
    [teams, selectedTeamId]
  );

  const openModal = useCallback((mode: Exclude<WorkspaceModalMode, null>) => {
    setModalMode(mode);
  }, []);

  const closeModal = useCallback(() => {
    setModalMode(null);
  }, []);

  const value = useMemo<WorkspaceContextValue>(
    () => ({
      teams,
      loadingTeams,
      selectedTeamId,
      selectedProjectId,
      selectedTeam,
      selectedProject,
      loadingProject,
      searchQuery,
      setSearchQuery,
      modalMode,
      openModal,
      closeModal,
      refreshTeams,
      refreshProject,
      updateSelectedProject,
      selectTeam,
      selectProject,
      createTeam,
      createProject,
      acceptInvitation,
    }),
    [
      teams,
      loadingTeams,
      selectedTeamId,
      selectedProjectId,
      selectedTeam,
      selectedProject,
      loadingProject,
      searchQuery,
      modalMode,
      openModal,
      closeModal,
      refreshTeams,
      refreshProject,
      updateSelectedProject,
      selectTeam,
      selectProject,
      createTeam,
      createProject,
      acceptInvitation,
    ]
  );

  return <WorkspaceContext.Provider value={value}>{children}</WorkspaceContext.Provider>;
}

export function useWorkspace(): WorkspaceContextValue {
  const ctx = useContext(WorkspaceContext);
  if (!ctx) {
    throw new Error('useWorkspace debe usarse dentro de WorkspaceProvider.');
  }
  return ctx;
}
