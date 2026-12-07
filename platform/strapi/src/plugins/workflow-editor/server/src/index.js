'use strict';

const routes = require('./routes');
const controllers = require('./controllers');

module.exports = {
  register({ strapi }) {
    strapi.log.info('[pulse] Workflow Editor plugin registered');
  },
  bootstrap({ strapi }) {
    strapi.log.info('[pulse] Workflow Editor plugin bootstrapped');
  },
  routes,
  controllers,
};
