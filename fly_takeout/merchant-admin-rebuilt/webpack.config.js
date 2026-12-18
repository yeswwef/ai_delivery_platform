const path = require('path')
const webpack = require('webpack')

module.exports = (env, argv) => {
  const isDev = argv && argv.mode === 'development'
  const apiTarget = process.env.DEV_API_TARGET || 'http://localhost:8080'
  const directBackend = !process.env.DEV_API_TARGET || process.env.DEV_API_TARGET === 'http://localhost:8080'

  const config = {
    mode: isDev ? 'development' : 'production',
    entry: './src/main.build.ts',
    output: {
      path: path.resolve(__dirname, 'dist'),
      filename: 'js/app.js',
      publicPath: process.env.PUBLIC_PATH || '/',
      clean: false
    },
    resolve: {
      alias: { '@': path.resolve(__dirname, 'src') },
      extensions: ['.ts', '.js', '.vue', '.json'],
      fallback: { 'path': require.resolve('path/') }
    },
    module: {
      rules: [
        {
          test: /\.ts$/,
          use: [{ loader: 'ts-loader', options: { transpileOnly: true, configFile: path.resolve(__dirname, 'tsconfig.json') } }],
          exclude: /node_modules/
        },
        { test: /\.vue$/, type: 'javascript/auto' },
        { test: /\.css$/, use: ['style-loader', 'css-loader'] },
        { test: /\.(png|jpe?g|gif|svg)$/i, type: 'asset/resource', generator: { filename: 'assets/[name].[hash:8][ext]' } },
        { test: /\.(mp3|wav|ogg)$/i, type: 'asset/resource', generator: { filename: 'media/[name].[hash:8][ext]' } },
        { test: /\.(woff2?|eot|ttf|otf)$/i, type: 'asset/resource', generator: { filename: 'fonts/[name].[hash:8][ext]' } }
      ]
    },
    plugins: [
      new webpack.ProvidePlugin({ process: 'process/browser' }),
      new webpack.DefinePlugin({
        'process.env.NODE_ENV': JSON.stringify(isDev ? 'development' : 'production'),
        'process.env.BASE_URL': JSON.stringify('/'),
        'process.env.VUE_APP_BASE_API': JSON.stringify('/api'),
        'process.env.VUE_APP_DELETE_PERMISSIONS': JSON.stringify('false'),
        'process.env.VUE_APP_SOCKET_URL': '(typeof window !== "undefined" ? ((window.location.protocol === "https:" ? "wss://" : "ws://") + window.location.host + "/ws/") : "ws://localhost:8080/ws/")'
      })
    ],
    performance: { hints: false },
    stats: 'errors-warnings',
    devtool: isDev ? 'eval-cheap-module-source-map' : false
  }

  if (isDev) {
    config.devServer = {
      port: Number(process.env.DEV_PORT || 8091),
      host: '0.0.0.0',
      historyApiFallback: true,
      hot: true,
      allowedHosts: 'all',
      static: [
        { directory: path.resolve(__dirname, 'dev-public'), publicPath: '/' },
        { directory: path.resolve(__dirname, '../nginx-1.20.2/html/sky/css'), publicPath: '/css' },
        { directory: path.resolve(__dirname, '../nginx-1.20.2/html/sky/img'), publicPath: '/img' },
        { directory: path.resolve(__dirname, '../nginx-1.20.2/html/sky/fonts'), publicPath: '/fonts' },
        { directory: path.resolve(__dirname, '../nginx-1.20.2/html/sky/media'), publicPath: '/media' }
      ],
      proxy: [
        directBackend
          ? { context: ['/api'], target: apiTarget, changeOrigin: true, pathRewrite: { '^/api': '/admin' } }
          : { context: ['/api'], target: apiTarget, changeOrigin: true },
        { context: ['/upload'], target: directBackend ? 'http://localhost:8080' : 'http://localhost', changeOrigin: true },
        { context: ['/ws'], target: 'http://localhost:8080', ws: true, changeOrigin: true }
      ],
      client: { overlay: { errors: true, warnings: false, runtimeErrors: false } }
    }
  }

  return config
}
