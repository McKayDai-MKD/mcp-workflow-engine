'use strict';

module.exports = {
  'content-api': {
    type: 'content-api',
    routes: [
      {
        method: 'GET',
        path: '/workflows/:documentId/instances',
        handler: 'instances.listForWorkflow',
        config: { auth: false, policies: [] },
      },
      {
        method: 'GET',
        path: '/instances/by-entity',
        handler: 'instances.instancesByEntity',
        config: { auth: false, policies: [] },
      },
      {
        method: 'GET',
        path: '/instances/:documentId/executions',
        handler: 'instances.executions',
        config: { auth: false, policies: [] },
      },
      {
        method: 'POST',
        path: '/instances/:documentId/resume',
        handler: 'instances.resume',
        config: { auth: false, policies: [] },
      },
      {
        method: 'POST',
        path: '/instances/:documentId/cancel',
        handler: 'instances.cancel',
        config: { auth: false, policies: [] },
      },
      {
        method: 'POST',
        path: '/workflow-instances',
        handler: 'instances.createInstance',
        config: { auth: false, policies: [] },
      },
      {
        method: 'POST',
        path: '/workflow-instances/trigger',
        handler: 'instances.trigger',
        config: { auth: false, policies: [] },
      },
      {
        method: 'POST',
        path: '/instances/:documentId/executions',
        handler: 'instances.createExecution',
        config: { auth: false, policies: [] },
      },
    ],
  },
};
