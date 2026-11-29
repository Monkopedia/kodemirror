// #614: karma-webpack defaults its bundle to os.tmpdir()/_karma_webpack_<random> and never
// removes it. The kodemirror.library convention plugin sets KODEMIRROR_KARMA_WEBPACK_OUTPUT to a
// directory under the module's build/ instead; karma-webpack merges this over its defaults.
if (process.env.KODEMIRROR_KARMA_WEBPACK_OUTPUT) {
    config.webpack = config.webpack || {};
    config.webpack.output = Object.assign({}, config.webpack.output, {
        path: process.env.KODEMIRROR_KARMA_WEBPACK_OUTPUT
    });
}
